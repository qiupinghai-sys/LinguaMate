package com.linguamate.course;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.*;
import com.linguamate.auth.Accounts.Profile;
import com.linguamate.common.ApiFailure;
import static com.linguamate.common.ApiFailure.Code.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class PracticeApi {
    final JdbcTemplate db;
    final ObjectMapper json;
    private final Grading grading;
    public PracticeApi(JdbcTemplate db,ObjectMapper json,Grading grading) {
        this.grading=grading;
        this.db=db;
        this.json=json;
    }

    record Answer(@NotNull @Positive Long questionId,@NotBlank String answer) {}

    @PostMapping("/practice-sessions/{sessionId}/answers")
    @Transactional
    public ResponseEntity<Attempt> submit(@AuthenticationPrincipal Profile user,@PathVariable Long sessionId,
            @Valid @RequestBody Answer body,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        lock(user,key);
        Attempt a=find(user,sessionId,body.questionId);
        var prior=db.queryForList("""
            SELECT id FROM exercise_attempts WHERE user_id=? AND request_id=?
            """,Long.class,user.id(),key);
        var row=grading.row(user.id(),sessionId,body.questionId);
        if(!prior.isEmpty()) {
            if(prior.getFirst()!=row.id() || !body.answer.equals(a.answer)) throw new ApiFailure(IDEMPOTENCY_CONFLICT);
            return response(a);
        }
        if(!a.status.equals("UNANSWERED")) throw new ApiFailure(ALREADY_SUBMITTED);
        int length=body.answer.codePointCount(0,body.answer.length());
        if(length>(a.question.kind.equals("BLANK")?100:300) ||
            (a.question.kind.equals("SINGLE") && a.question.options.stream().noneMatch(o->o.id().equals(body.answer))))
            throw new ApiFailure(VALIDATION_ERROR);
        grading.checkQuota(user.id(),row.snapshot(),body.answer);
        db.update("""
            UPDATE exercise_attempts SET answer_text=?,request_id=?,status='PENDING',submitted_at=NOW(3)
            WHERE id=? AND status='UNANSWERED'
            """,body.answer,key,row.id());
        db.update("UPDATE exercise_sessions SET updated_at=NOW(3) WHERE id=?",sessionId);
        if(row.snapshot().path("gradingMode").asText().equals("RULE"))
            grading.rule(row,body.answer);
        return response(find(user,sessionId,body.questionId));
    }

    @PostMapping("/practice-sessions/{sessionId}/questions/{questionId}/retry")
    @Transactional
    public ResponseEntity<Attempt> retry(@AuthenticationPrincipal Profile user,@PathVariable Long sessionId,
                                          @PathVariable Long questionId) {
        lock(user,"retry");
        var a=find(user,sessionId,questionId);
        if(a.status.equals("UNANSWERED")) throw new ApiFailure(INVALID_STATE);
        if(a.status.equals("FAILED")) db.update("""
            UPDATE exercise_attempts SET status='PENDING'
            WHERE user_id=? AND session_id=? AND exercise_id=? AND status='FAILED'
            """,user.id(),sessionId,questionId);
        return response(find(user,sessionId,questionId));
    }

    private Attempt find(Profile user,Long sessionId,Long question) {
        return get(user,sessionId).attempts.stream().filter(a->a.question.id.equals(question))
            .findFirst().orElseThrow(()->new ApiFailure(RESOURCE_NOT_FOUND));
    }

    private ResponseEntity<Attempt> response(Attempt a) {
        return ResponseEntity.status(a.status.equals("PENDING")?202:200).body(a);
    }

    record Version(@NotNull @Positive Long versionId) {}
    record Brief(Long id,Long courseId,Long versionId,String title,String status,int gradedCount,int questionCount,Instant updatedAt) {}
    record Question(Long id,int position,String kind,String prompt,List<LessonBook.Option> options) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Attempt(Question question,String status,String answer,JsonNode feedback,Instant submittedAt) {}
    record Practice(Brief session,List<Attempt> attempts,String courseStatus) {}

    JsonNode parse(String raw) {
        try {return json.readTree(raw);}
        catch(java.io.IOException e) {throw new IllegalStateException(e);}
    }

    void lock(Profile user,String key) {
        if(key==null || key.isBlank() || key.length()>64 || !key.equals(key.strip()))
            throw new ApiFailure(VALIDATION_ERROR);
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,user.id());
    }

    @PostMapping("/courses/{courseId}/practice-sessions")
    @Transactional
    public ResponseEntity<Practice> start(@AuthenticationPrincipal Profile user,@PathVariable Long courseId,
            @Valid @RequestBody Version body,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        lock(user,key);
        var previous=db.queryForList("SELECT id FROM exercise_sessions WHERE user_id=? AND request_id=?",Long.class,user.id(),key);
        if(!previous.isEmpty()) {
            Practice result=get(user,previous.getFirst());
            if(!result.session.courseId.equals(courseId)||!result.session.versionId.equals(body.versionId))
                throw new ApiFailure(IDEMPOTENCY_CONFLICT);
            return ResponseEntity.ok(result);
        }
        var live=db.queryForList("SELECT id FROM course_versions WHERE live_course_id=? FOR SHARE",Long.class,courseId);
        if(live.isEmpty()) throw new ApiFailure(RESOURCE_NOT_FOUND);
        if(!live.getFirst().equals(body.versionId)) throw new ApiFailure(VERSION_CHANGED);
        var active=db.queryForList("""
            SELECT id FROM exercise_sessions WHERE user_id=? AND version_id=? AND status='IN_PROGRESS'
            """,Long.class,user.id(),body.versionId);
        if(!active.isEmpty()) return ResponseEntity.ok(get(user,active.getFirst()));
        int count=db.queryForObject("SELECT COUNT(*) FROM grammar_exercises WHERE version_id=?",Integer.class,body.versionId);
        if(count<3||count>5) throw new ApiFailure(INVALID_STATE);
        db.update("""
            INSERT INTO exercise_sessions(user_id,version_id,request_id,status,question_count)
            VALUES(?,?,?,'IN_PROGRESS',?)
            """,user.id(),body.versionId,key,count);
        Long id=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        int inserted=db.update("""
            INSERT INTO exercise_attempts(session_id,user_id,version_id,exercise_id,position_no,question_snapshot,status)
            SELECT ?,?,version_id,id,position_no,JSON_OBJECT('kind',kind,'prompt',prompt_text,'options',options_json,
                'answers',answer_key,'gradingMode',grading_mode,'rubric',rubric,'explanation',explanation),'UNANSWERED'
            FROM grammar_exercises WHERE version_id=? ORDER BY position_no
            """,id,user.id(),body.versionId);
        if(inserted!=count) throw new ApiFailure(INVALID_STATE);
        return ResponseEntity.status(201).body(get(user,id));
    }

    @GetMapping("/practice-sessions/{sessionId}")
    @Transactional(readOnly=true)
    public Practice get(@AuthenticationPrincipal Profile user,@PathVariable Long sessionId) {
        var attempts=db.query("""
            SELECT * FROM exercise_attempts WHERE session_id=? AND user_id=? ORDER BY position_no
            """,(r,i)->{
            var q=parse(r.getString("question_snapshot"));
            var options=json.convertValue(q.get("options"),LessonBook.Option[].class);
            var question=new Question(r.getLong("exercise_id"),r.getInt("position_no"),q.get("kind").asText(),
                q.get("prompt").asText(),options==null?List.of():Arrays.asList(options));
            var submitted=r.getTimestamp("submitted_at");
            var status=r.getString("status");
            return new Attempt(question,status,r.getString("answer_text"),
                status.equals("GRADED")?parse(r.getString("feedback")):null,submitted==null?null:submitted.toInstant());
        },sessionId,user.id());
        int graded=(int)attempts.stream().filter(a->a.status.equals("GRADED")).count();
        return db.query("""
            SELECT s.*,v.title,v.course_id,COALESCE(p.status,'NOT_STARTED') progress
            FROM exercise_sessions s JOIN course_versions v ON v.id=s.version_id
            LEFT JOIN learning_records p ON p.course_id=v.course_id AND p.user_id=s.user_id
            WHERE s.id=? AND s.user_id=?
            """,(r,i)->new Practice(new Brief(sessionId,r.getLong("course_id"),r.getLong("version_id"),
                r.getString("title"),r.getString("status"),graded,r.getInt("question_count"),
                r.getTimestamp("updated_at").toInstant()),attempts,r.getString("progress")),sessionId,user.id())
            .stream().findFirst().orElseThrow(()->new ApiFailure(RESOURCE_NOT_FOUND));
    }
}
