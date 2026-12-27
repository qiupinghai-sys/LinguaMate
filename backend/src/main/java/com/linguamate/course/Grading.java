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
    private final SentenceReviewer reviewer;

    Grading(JdbcTemplate db,ObjectMapper json,TransactionTemplate tx,SentenceReviewer reviewer) {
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

    void review(long user,long session,long question) {
        var r=row(user,session,question);
        if(!r.status.equals("PENDING")) return;
        ObjectNode result;
        try { result=reviewer.review(r.snapshot,r.answer); }
        catch(RuntimeException unavailable) {
            db.update("UPDATE exercise_attempts SET status='FAILED' WHERE id=? AND status='PENDING'",r.id);
            return;
        }
        tx.executeWithoutResult(t->{
            db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,user);
            save(r,result);
        });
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
