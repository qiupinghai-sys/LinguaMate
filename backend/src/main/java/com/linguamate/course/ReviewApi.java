package com.linguamate.course;

import com.linguamate.auth.Accounts.Profile;
import com.linguamate.common.ApiFailure;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ReviewApi {
    private final JdbcTemplate db;
    public ReviewApi(JdbcTemplate db) { this.db=db; }

    record Scenario(Long id,String code,String title,boolean enabled,boolean recommended) {}
    @GetMapping("/scenarios")
    public Map<String,List<Scenario>> scenarios(@RequestParam(required=false) Long versionId) {
        if(versionId==null || versionId<=0) throw new ApiFailure(ApiFailure.Code.VALIDATION_ERROR);
        var rows=db.query("""
            SELECT s.id,s.code,s.title FROM course_versions v
            JOIN course_scenarios cs ON cs.version_id=v.id
            JOIN conversation_scenarios s ON s.id=cs.scenario_id
            WHERE v.status='PUBLISHED' AND v.id=? AND s.enabled
            ORDER BY cs.priority_no,s.id
            """,(r,i)->new Scenario(r.getLong(1),r.getString(2),r.getString(3),true,true),versionId);
        return Map.of("items",rows);
    }

    record Item(Long courseId,String title,String level,Long sessionId,int errors,LocalDate dueDate) {}
    record Queue(LocalDate today,List<Item> items) {}
    static final ZoneId TOKYO=ZoneId.of("Asia/Tokyo");
    static int interval(int errors,int streak) {
        if(errors>0) return 0;
        return switch(streak) {case 1 -> 1; case 2 -> 3; case 3 -> 7; case 4 -> 14; default -> 30;};
    }

    @GetMapping("/me/reviews")
    public Queue reviews(@AuthenticationPrincipal Profile user) {
        var rows=db.query("""
            WITH rounds AS (
              SELECT s.id,s.version_id,s.completed_at,COUNT(e.id) mistakes
              FROM exercise_sessions s
              JOIN course_versions v ON v.id=s.version_id AND v.status='PUBLISHED'
              JOIN exercise_attempts a ON a.session_id=s.id
              LEFT JOIN error_records e ON e.attempt_id=a.id
              WHERE s.user_id=? AND s.status='COMPLETED'
              GROUP BY s.id,s.version_id,s.completed_at
            ), ranked AS (
              SELECT rounds.*,ROW_NUMBER() OVER (PARTITION BY version_id ORDER BY completed_at DESC,id DESC) seq
              FROM rounds
            ), streak AS (
              SELECT version_id,COALESCE(MIN(CASE WHEN mistakes>0 THEN seq END)-1,COUNT(*)) clean
              FROM ranked GROUP BY version_id
            )
            SELECT v.course_id,v.title,v.jlpt_level,r.id,r.mistakes,r.completed_at,t.clean
            FROM ranked r JOIN streak t ON t.version_id=r.version_id
            JOIN course_versions v ON v.id=r.version_id WHERE r.seq=1
            """,(r,i)->{
            int errors=r.getInt("mistakes");
            var date=r.getTimestamp("completed_at").toInstant().atZone(TOKYO).toLocalDate();
            return new Item(r.getLong("course_id"),r.getString("title"),r.getString("jlpt_level"),
                r.getLong("id"),errors,date.plusDays(interval(errors,r.getInt("clean"))));
        },user.id());
        rows.sort(Comparator.comparingInt(Item::errors).reversed().thenComparing(Item::dueDate).thenComparing(Item::courseId));
        return new Queue(LocalDate.now(TOKYO),rows);
    }
}
