package com.linguamate.course;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnWebApplication
public class ReviewWorker {
    private final JdbcTemplate db;
    private final Grading grading;
    ReviewWorker(JdbcTemplate db,Grading grading) {
        this.db=db;
        this.grading=grading;
    }

    @Scheduled(fixedDelay=1000)
    public void poll() {
        var rows=db.query("""
            SELECT user_id,session_id,exercise_id FROM exercise_attempts
            WHERE status='PENDING' ORDER BY updated_at,id LIMIT 10
            """,(r,i)->new long[]{r.getLong(1),r.getLong(2),r.getLong(3)});
        for(var ids:rows) grading.review(ids[0],ids[1],ids[2]);
    }
}
