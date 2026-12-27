package com.linguamate.course;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;

@Service
class Grading {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final ApiReviewer reviewer;

    Grading(JdbcTemplate db,ObjectMapper json,TransactionTemplate tx,ApiReviewer reviewer) {
        this.db=db;
        this.json=json;
        this.tx=tx;
        this.reviewer=reviewer;
    }

    record Row(long id,long session,long user,JsonNode snapshot,String answer,String status) {}

    Row row(long user,long session,long question) {
        return db.queryForObject("""
            SELECT * FROM exercise_attempts WHERE user_id=? AND session_id=? AND exercise_id=?
            """,(r,i)->{
            try {
                return new Row(r.getLong("id"),session,user,json.readTree(r.getString("question_snapshot")),
                    r.getString("answer_text"),r.getString("status"));
            } catch(java.io.IOException e) {throw new IllegalStateException(e);}
        },user,session,question);
    }

    void rule(Row row,String answer) {
        var q=row.snapshot;
        var keys=q.path("answers");
        boolean correct=false;
        for(var key:keys) if(key.asText().equals(answer.strip())) correct=true;
        String ref=keys.get(0).asText();
        for(var option:q.path("options")) if(option.path("id").asText().equals(ref))
            ref=ref+" · "+option.path("text").asText();
        save(row,json.createObjectNode().put("correct",correct).put("reference",ref)
            .put("explanation",q.path("explanation").asText()));
    }

    private static final java.time.ZoneId ZONE=java.time.ZoneId.of("Asia/Tokyo");

    void checkQuota(long user,JsonNode q,String answer) {
        if(!reviewer.configured() || !q.path("gradingMode").asText().equals("AI")) return;
        for(var sample:q.path("answers")) if(sample.asText().equals(answer.strip())) return;
        var today=java.time.LocalDate.now(ZONE);
        int n=db.queryForObject("""
            SELECT COUNT(*) FROM exercise_attempts
            WHERE user_id=? AND submitted_at>=? AND submitted_at<?
              AND question_snapshot->>'$.gradingMode'='AI'
            """,Integer.class,user,today.atStartOfDay(ZONE).toInstant(),today.plusDays(1).atStartOfDay(ZONE).toInstant());
        if(n>=20) throw new com.linguamate.common.ApiFailure(
            com.linguamate.common.ApiFailure.Code.QUOTA_EXCEEDED,today.plusDays(1).atStartOfDay(ZONE).toInstant());
    }

    void review(long user,long session,long question) {
        var r=row(user,session,question);
        if(!r.status.equals("PENDING")) return;
        boolean remote=reviewer.configured();
        for(var sample:r.snapshot.path("answers")) if(sample.asText().equals(r.answer.strip())) remote=false;
        String task="grade-"+r.id;
        if(remote) db.update("""
            INSERT INTO ai_usage_logs(user_id,request_id,attempt_no,feature,provider,model_name,prompt_version,status)
            SELECT ?,?,COALESCE(MAX(attempt_no),0)+1,'GRADE',?,?,'grade-v1','PENDING'
            FROM ai_usage_logs WHERE request_id=?
            """,user,task,reviewer.provider,reviewer.model,task);
        long start=System.nanoTime();
        ObjectNode result;
        try {
            result=reviewer.review(r.snapshot,r.answer);
            if(remote) finishLog(task,"SUCCESS",start,result.remove("_usage"));
        }
        catch(RuntimeException unavailable) {
            if(remote) finishLog(task,"FAILED",start,null);
            db.update("UPDATE exercise_attempts SET status='FAILED' WHERE id=? AND status='PENDING'",r.id);
            return;
        }
        tx.executeWithoutResult(t->{
            db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,user);
            save(r,result);
        });
    }

    private void finishLog(String task,String status,long start,JsonNode usage) {
        db.update("""
            UPDATE ai_usage_logs SET status=?,finished_at=NOW(3),latency_ms=?,input_tokens=?,output_tokens=?
            WHERE request_id=? AND status='PENDING' ORDER BY attempt_no DESC LIMIT 1
            """,status,(System.nanoTime()-start)/1000000,
            usage!=null && usage.hasNonNull("prompt_tokens")?usage.get("prompt_tokens").asInt():null,
            usage!=null && usage.hasNonNull("completion_tokens")?usage.get("completion_tokens").asInt():null,task);
    }

    private void save(Row r,ObjectNode feedback) {
        int changed=db.update("""
            UPDATE exercise_attempts SET feedback=?,status='GRADED',graded_at=NOW(3)
            WHERE id=? AND status='PENDING'
            """,feedback.toString(),r.id);
        if(changed==0) return;
        if(feedback.path("correct").isBoolean() && (!feedback.path("correct").asBoolean() || !feedback.path("natural").asBoolean(true))) {
            db.update("""
                INSERT INTO error_records(user_id,attempt_id,version_id,error_no,kind,original_text,corrected_text,explanation,occurred_at)
                SELECT user_id,id,version_id,1,?,answer_text,?,?,submitted_at FROM exercise_attempts WHERE id=?
                """,feedback.path("correct").asBoolean()?"UNNATURAL":"GRAMMAR",
                feedback.path("correction").asText(feedback.path("reference").asText()),feedback.path("explanation").asText(),r.id);
        }
        int remaining=db.queryForObject("""
            SELECT COUNT(*) FROM exercise_attempts WHERE session_id=? AND status<>'GRADED'
            """,Integer.class,r.session);
        if(remaining==0) db.update("""
            UPDATE exercise_sessions SET status='COMPLETED',completed_at=NOW(3),updated_at=NOW(3) WHERE id=?
            """,r.session);
        else db.update("UPDATE exercise_sessions SET updated_at=NOW(3) WHERE id=?",r.session);
    }
}
