package com.linguamate.course;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.linguamate.auth.Accounts.Profile;
import com.linguamate.common.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/courses")
@Transactional(readOnly=true)
public class CourseApi {
    private final JdbcTemplate db;
    private final PlanStore plans;
    public CourseApi(JdbcTemplate db,PlanStore plans) { this.db=db; this.plans=plans; }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Course(Long id,Long versionId,String title,String level,String category,String summary,String status,
                  String code,String series,Integer lessonNo) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Detail(Course course,String connection,String explanation,List<LessonBook.Example> examples,
                  String usage,String commonErrors,String comparison,Long activeSessionId,List<Long> recommendedScenarioIds,
                  LessonPlan.View plan,List<String> poolSkills,int examSize) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Progress(Long courseId,String status,Instant lastStudiedAt,Instant completedAt) {}
    public record Filter(@Pattern(regexp="N[345]") String level,@Size(min=1,max=60) String category,
                         @Pattern(regexp="NOT_STARTED|IN_PROGRESS|COMPLETED") String status) {}

    private static final String FROM="""
        FROM course_versions v JOIN grammar_courses c ON c.id=v.course_id
        LEFT JOIN lesson_plans lp ON lp.version_id=v.id
        LEFT JOIN learning_records p ON p.course_id=v.course_id AND p.user_id=?
        WHERE v.status='PUBLISHED'
        """;
    private static final String SELECT="SELECT v.*,c.code,lp.series,lp.lesson_no,COALESCE(p.status,'NOT_STARTED') AS progress ";
    private Course course(ResultSet r,int index) throws SQLException {
        return new Course(r.getLong("course_id"),r.getLong("id"),r.getString("title"),r.getString("jlpt_level"),
                r.getString("category"),r.getString("summary"),r.getString("progress"),
                r.getString("code"),r.getString("series"),r.getObject("lesson_no",Integer.class));
    }

    @GetMapping
    public PageQuery.Result<Course> list(@AuthenticationPrincipal Profile user,@Valid @ModelAttribute Filter filter,
                                         @Valid @ModelAttribute PageQuery page) {
        List<Object> args=new ArrayList<>();
        args.add(user.id());
        String sql=FROM;
        if(filter.level()!=null) { sql+=" AND v.jlpt_level=?"; args.add(filter.level()); }
        if(filter.category()!=null) { sql+=" AND v.category=?"; args.add(filter.category()); }
        if(filter.status()!=null) { sql+=" AND COALESCE(p.status,'NOT_STARTED')=?"; args.add(filter.status()); }
        long count=db.queryForObject("SELECT COUNT(*) "+sql,Long.class,args.toArray());
        args.add(page.size());
        args.add(page.offset());
        return page.result(db.query(SELECT+sql+"""
             ORDER BY (c.code REGEXP '^starter-[0-9]{2}$') DESC,
              CASE WHEN c.code REGEXP '^starter-[0-9]{2}$' THEN COALESCE(lp.lesson_no,CAST(RIGHT(c.code,2) AS UNSIGNED)) END,
              lp.series,lp.lesson_no,v.jlpt_level DESC,v.course_id LIMIT ? OFFSET ?
            """,
                this::course,args.toArray()),count);
    }

    @GetMapping("/categories")
    public Map<String,List<String>> categories() {
        return Map.of("items",db.queryForList(
            "SELECT DISTINCT category FROM course_versions WHERE status='PUBLISHED' ORDER BY category",String.class));
    }

    @GetMapping("/{courseId}")
    public Detail detail(@AuthenticationPrincipal Profile user,@PathVariable Long courseId) {
        return db.query(SELECT+FROM+" AND v.course_id=?",(r,i)->{
            var item=course(r,i);
            var examples=db.query("""
                SELECT sentence_ja,translation_zh FROM grammar_examples WHERE version_id=? ORDER BY position_no
                """,(e,n)->new LessonBook.Example(e.getString(1),e.getString(2)),item.versionId());
            var scenes=db.queryForList("""
                SELECT cs.scenario_id FROM course_scenarios cs JOIN conversation_scenarios s ON s.id=cs.scenario_id
                WHERE cs.version_id=? AND s.enabled ORDER BY cs.priority_no
                """,Long.class,item.versionId());
            var active=db.queryForList("""
                SELECT id FROM exercise_sessions WHERE user_id=? AND version_id=? AND status='IN_PROGRESS' AND practice_mode='FULL'
                ORDER BY updated_at DESC,id DESC LIMIT 1
                """,Long.class,user.id(),item.versionId());
            return new Detail(item,r.getString("connection_rule"),r.getString("explanation_zh"),examples,
                r.getString("usage_notes"),r.getString("common_errors"),r.getString("comparison"),
                active.isEmpty()?null:active.getFirst(),scenes,plans.view(item.versionId()),
                db.queryForList("""
                    SELECT DISTINCT spec->>'$.skill' FROM grammar_exercises
                    WHERE version_id=? AND spec->>'$.exam'='false' ORDER BY 1
                    """,String.class,item.versionId()),
                db.queryForObject("SELECT COUNT(*) FROM grammar_exercises WHERE version_id=? AND spec->>'$.exam'='true'",
                    Integer.class,item.versionId()));
        },user.id(),courseId).stream().findFirst().orElseThrow(()->new ApiFailure(ApiFailure.Code.RESOURCE_NOT_FOUND));
    }

    private LessonPlan.View livePlan(long courseId){
        var versions=db.queryForList("SELECT id FROM course_versions WHERE live_course_id=?",Long.class,courseId);
        if(versions.isEmpty())throw new ApiFailure(ApiFailure.Code.RESOURCE_NOT_FOUND);
        return plans.view(versions.getFirst());
    }

    @GetMapping("/{courseId}/units/{pointCode}")
    public LessonPlan.Point point(@PathVariable Long courseId,@PathVariable String pointCode){
        var plan=livePlan(courseId);
        if(plan!=null)for(var p:plan.points())if(p.code().equals(pointCode))return p;
        throw new ApiFailure(ApiFailure.Code.RESOURCE_NOT_FOUND);
    }

    @GetMapping("/{courseId}/words")
    public List<LessonPlan.Word> words(@PathVariable Long courseId){
        var plan=livePlan(courseId);
        return plan==null?List.of():plan.words();
    }

    @PostMapping("/{courseId}/start")
    @Transactional
    public Progress start(@AuthenticationPrincipal Profile user,@PathVariable Long courseId) {
        if(db.queryForList("SELECT id FROM course_versions WHERE live_course_id=? FOR SHARE",Long.class,courseId).isEmpty())
            throw new ApiFailure(ApiFailure.Code.RESOURCE_NOT_FOUND);
        db.update("""
            INSERT INTO learning_records(user_id,course_id,status,last_studied_at)
            VALUES(?,?,'IN_PROGRESS',CURRENT_TIMESTAMP(3))
            ON DUPLICATE KEY UPDATE last_studied_at=GREATEST(last_studied_at,CURRENT_TIMESTAMP(3))
            """,user.id(),courseId);
        return progress(user,courseId);
    }

    record Complete(@NotNull @Positive Long sessionId) {}

    @PostMapping("/{courseId}/complete")
    @Transactional
    public Progress complete(@AuthenticationPrincipal Profile user,@PathVariable Long courseId,
                             @Valid @RequestBody Complete body) {
        var sessions=db.queryForList("""
            SELECT IF(s.practice_mode IN ('FULL','TEST'),s.status,'PARTIAL') FROM exercise_sessions s JOIN course_versions v ON s.version_id=v.id
            WHERE s.id=? AND s.user_id=? AND v.course_id=? FOR SHARE
            """,String.class,body.sessionId,user.id(),courseId);
        if(sessions.isEmpty()) throw new ApiFailure(ApiFailure.Code.RESOURCE_NOT_FOUND);
        if(!sessions.getFirst().equals("COMPLETED")) throw new ApiFailure(ApiFailure.Code.INVALID_STATE);
        db.update("""
            INSERT INTO learning_records(user_id,course_id,status,last_studied_at,completed_at)
            VALUES(?,?,'COMPLETED',NOW(3),NOW(3))
            ON DUPLICATE KEY UPDATE status='COMPLETED',completed_at=COALESCE(completed_at,NOW(3)),
                last_studied_at=GREATEST(last_studied_at,NOW(3))
            """,user.id(),courseId);
        return progress(user,courseId);
    }

    private Progress progress(Profile user,Long courseId) {
        return db.queryForObject("SELECT * FROM learning_records WHERE user_id=? AND course_id=?",(r,i)->{
            var completed=r.getTimestamp("completed_at");
            return new Progress(courseId,r.getString("status"),r.getTimestamp("last_studied_at").toInstant(),
                completed==null?null:completed.toInstant());
        },user.id(),courseId);
    }
}
