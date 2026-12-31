package com.linguamate.course;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import com.linguamate.common.ApiFailure;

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

    void structured(Row row,String answer){
        save(row,PoolGrader.grade(row.snapshot,answer));
    }

    void rule(Row row,String answer) {
        var q=row.snapshot;
        var keys=q.path("answers");
        boolean correct=false;
        if(q.path("prompt").asText().startsWith("変換｜")) {
            correct=SentenceRules.accepts(q,answer);
        } else {
            for(var key:keys) if(key.asText().equals(answer.strip())) correct=true;
        }
        String ref=keys.get(0).asText();
        for(var option:q.path("options")) if(option.path("id").asText().equals(ref))
            ref=ref+" · "+option.path("text").asText();
        save(row,json.createObjectNode().put("correct",correct).put("reference",ref)
            .put("explanation",q.path("explanation").asText()));
    }

    private static final java.time.ZoneId ZONE=java.time.ZoneId.of("Asia/Tokyo");

    boolean available() { return reviewer.configured(); }

    void sentence(Row row,String answer) {
        save(row,SentenceRules.grade(row.snapshot,answer));
    }

    // Resume pending submissions from older clients without sending them to a provider.
    void review(long user,long session,long question) {
        tx.executeWithoutResult(t->{
            db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,user);
            var r=row(user,session,question);
            if(!r.status.equals("PENDING")) return;
            if(r.snapshot.hasNonNull("spec"))structured(r,r.answer);
            else if(r.snapshot.path("kind").asText().equals("SENTENCE")) sentence(r,r.answer);
            else rule(r,r.answer);
        });
    }

    ObjectNode advice(Row r) {
        if(!available()) throw new ApiFailure(ApiFailure.Code.SERVICE_UNAVAILABLE);
        String task="advice-"+java.util.UUID.randomUUID();
        tx.executeWithoutResult(t->{
            db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,r.user);
            var today=java.time.LocalDate.now(ZONE);
            int n=db.queryForObject("""
                SELECT COUNT(*) FROM ai_usage_logs WHERE user_id=? AND feature='GRADE'
                AND created_at>=? AND created_at<?
                """,Integer.class,r.user,today.atStartOfDay(ZONE).toInstant(),today.plusDays(1).atStartOfDay(ZONE).toInstant());
            if(n>=20) throw new ApiFailure(ApiFailure.Code.QUOTA_EXCEEDED,today.plusDays(1).atStartOfDay(ZONE).toInstant());
            db.update("""
                INSERT INTO ai_usage_logs(user_id,request_id,attempt_no,feature,provider,model_name,prompt_version,status)
                VALUES (?,?,1,'GRADE',?,?,'grade-v1','PENDING')
                """,r.user,task,reviewer.provider,reviewer.model);
        });
        long start=System.nanoTime();
        try {
            var result=reviewer.review(r.snapshot,r.answer);
            finishLog(task,"SUCCESS",start,result.remove("_usage"));
            return result;
        } catch(RuntimeException unavailable) {
            finishLog(task,"FAILED",start,null);
            throw new ApiFailure(ApiFailure.Code.SERVICE_UNAVAILABLE);
        }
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
        if(r.snapshot.hasNonNull("spec")&&feedback.path("correct").isBoolean()){
            // Retrying repairs the answer without turning it into an independent first pass.
            db.update("""
                INSERT INTO grammar_mastery(user_id,version_id,point_code,skill,evaluated,independent_passes)
                SELECT a.user_id,a.version_id,?,?,1,? FROM exercise_attempts a
                WHERE a.id=? AND NOT EXISTS(SELECT 1 FROM exercise_answer_history h WHERE h.attempt_id=a.id)
                ON DUPLICATE KEY UPDATE evaluated=evaluated+1,independent_passes=independent_passes+VALUES(independent_passes)
                """,r.snapshot.get("pointCode").asText(),r.snapshot.at("/spec/skill").asText(),
                feedback.path("correct").asBoolean()?1:0,r.id);
        }
        if(feedback.path("correct").isBoolean() && (!feedback.path("correct").asBoolean() || !feedback.path("natural").asBoolean(true))) {
            db.update("""
                INSERT INTO error_records(user_id,attempt_id,version_id,error_no,kind,original_text,corrected_text,explanation,occurred_at)
                SELECT user_id,id,version_id,1+(SELECT COUNT(*) FROM exercise_answer_history WHERE attempt_id=a.id),
                    ?,answer_text,?,?,submitted_at FROM exercise_attempts a WHERE id=?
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
        // Keep the next unfinished written question or a pending listening/speaking task.
        db.update("""
            INSERT INTO study_progress(session_id,user_id,version_id,revision,step_kind,position_no)
            SELECT s.id,s.user_id,s.version_id,1,
                CASE WHEN q.pos IS NOT NULL THEN 'WRITTEN' WHEN t.pos IS NOT NULL THEN 'TASK' ELSE 'DONE' END,
                COALESCE(q.pos,t.pos,1)
            FROM exercise_sessions s
            JOIN (SELECT MIN(position_no) pos FROM exercise_attempts WHERE session_id=? AND status<>'GRADED') q
            JOIN (SELECT MIN(k.position_no) pos FROM skill_tasks k JOIN exercise_sessions x ON x.version_id=k.version_id
                  WHERE x.id=? AND x.practice_mode='FULL' AND NOT EXISTS(SELECT 1 FROM skill_attempts a WHERE a.session_id=x.id
                    AND a.task_code=k.task_code AND a.outcome IN ('PASSED','SKIPPED'))) t
            WHERE s.id=?
            ON DUPLICATE KEY UPDATE revision=revision+1,step_kind=VALUES(step_kind),position_no=VALUES(position_no)
            """,r.session,r.session,r.session);
    }
}
