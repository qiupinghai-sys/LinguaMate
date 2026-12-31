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
    private final RoundPool pool;
    public PracticeApi(JdbcTemplate db,ObjectMapper json,Grading grading,RoundPool pool) {
        this.pool=pool;
        this.grading=grading;
        this.db=db;
        this.json=json;
    }

    record Answer(@NotNull @Positive Long questionId,@NotBlank String answer,String replaces) {}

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
        if(!db.queryForList("SELECT 1 FROM exercise_answer_history WHERE user_id=? AND request_id=?",user.id(),key).isEmpty())
            throw new ApiFailure(IDEMPOTENCY_CONFLICT);
        boolean redo=a.status.equals("FAILED") || (a.status.equals("GRADED") &&
            (a.feedback.path("mode").asText().equals("REVIEW") || !a.feedback.path("correct").asBoolean(true) || !a.feedback.path("natural").asBoolean(true)));
        if(!Objects.equals(body.replaces,a.requestId) || (!redo && !a.status.equals("UNANSWERED")))
            throw new ApiFailure(ALREADY_SUBMITTED);
        int length=body.answer.codePointCount(0,body.answer.length());
        if(length>(a.question.kind.equals("BLANK")?100:300) ||
            (a.question.kind.equals("SINGLE") && a.question.options.stream().noneMatch(o->o.id().equals(body.answer))))
            throw new ApiFailure(VALIDATION_ERROR);

        if(redo) {
            db.update("""
                INSERT INTO exercise_answer_history(attempt_id,user_id,request_id,answer_text,feedback,submitted_at)
                SELECT id,user_id,request_id,answer_text,feedback,submitted_at FROM exercise_attempts WHERE id=?
                """,row.id());
            db.update("UPDATE exercise_sessions SET status='IN_PROGRESS',completed_at=NULL WHERE id=?",sessionId);
        }
        db.update("""
            UPDATE exercise_attempts SET answer_text=?,request_id=?,status='PENDING',submitted_at=NOW(3),
                feedback=NULL,graded_at=NULL WHERE id=? AND status=?
            """,body.answer,key,row.id(),a.status);
        db.update("UPDATE exercise_sessions SET updated_at=NOW(3) WHERE id=?",sessionId);
        if(row.snapshot().hasNonNull("spec"))grading.structured(row,body.answer);
        else if(a.question.kind.equals("SENTENCE")) grading.sentence(row,body.answer);
        else if(row.snapshot().path("gradingMode").asText().equals("RULE"))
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

    @PostMapping("/practice-sessions/{sessionId}/questions/{questionId}/advice")
    public JsonNode advice(@AuthenticationPrincipal Profile user,@PathVariable Long sessionId,
                           @PathVariable Long questionId,@RequestParam String requestId) {
        var a=find(user,sessionId,questionId);
        if(!a.status.equals("GRADED") || !a.question.kind.equals("SENTENCE") || !requestId.equals(a.requestId))
            throw new ApiFailure(INVALID_STATE);
        var row=grading.row(user.id(),sessionId,questionId);
        if(!a.answer.equals(row.answer())) throw new ApiFailure(INVALID_STATE);
        return grading.advice(row);
    }

    private Attempt find(Profile user,Long sessionId,Long question) {
        return get(user,sessionId).attempts.stream().filter(a->a.question.id.equals(question))
            .findFirst().orElseThrow(()->new ApiFailure(RESOURCE_NOT_FOUND));
    }

    private ResponseEntity<Attempt> response(Attempt a) {
        return ResponseEntity.status(a.status.equals("PENDING")?202:200).body(a);
    }


    record Brief(Long id,Long courseId,Long versionId,String title,String status,int gradedCount,int questionCount,Instant updatedAt,String mode) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Question(Long id,int position,String kind,String prompt,List<LessonBook.Option> options,JsonNode spec,String pointCode) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Attempt(Question question,String status,String answer,JsonNode feedback,Instant submittedAt,String requestId,String originalAnswer) {}
    record Practice(Brief session,List<Attempt> attempts,String courseStatus,boolean aiAvailable,List<LessonBook.Example> speaking,Map<String,Object> selection) {}

    private Map<String,Object> selection(String scope){
        var parts=scope.split(":");
        Map<String,Object> options=new LinkedHashMap<>();
        options.put("mode",parts[0]);
        if(parts.length==5){
            if(!parts[1].isEmpty())options.put("pointCode",parts[1]);
            if(!parts[2].isEmpty())options.put("skill",parts[2]);
            if(!parts[3].isEmpty())options.put("difficulty",Integer.valueOf(parts[3]));
            options.put("size",Integer.valueOf(parts[4]));
        }
        return options;
    }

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
            @Valid @RequestBody RoundPool.Request body,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        lock(user,key);
        String scope=body.scope();
        var previous=db.queryForList("SELECT id FROM exercise_sessions WHERE user_id=? AND request_id=?",Long.class,user.id(),key);
        if(!previous.isEmpty()) {
            Practice result=get(user,previous.getFirst());
            if(!result.session.courseId.equals(courseId)||!result.session.versionId.equals(body.versionId())
                ||!scope.equals(db.queryForObject("SELECT practice_scope FROM exercise_sessions WHERE id=?",String.class,result.session.id)))
                throw new ApiFailure(IDEMPOTENCY_CONFLICT);
            return ResponseEntity.ok(result);
        }
        var live=db.queryForList("SELECT id FROM course_versions WHERE live_course_id=? FOR SHARE",Long.class,courseId);
        if(live.isEmpty()) throw new ApiFailure(RESOURCE_NOT_FOUND);
        if(!live.getFirst().equals(body.versionId())) throw new ApiFailure(VERSION_CHANGED);
        var active=db.queryForList("""
            SELECT id FROM exercise_sessions WHERE user_id=? AND version_id=? AND status='IN_PROGRESS' AND practice_scope=?
            """,Long.class,user.id(),body.versionId(),scope);
        if(!active.isEmpty()) return ResponseEntity.ok(get(user,active.getFirst()));
        long id=pool.create(user.id(),body,key);
        return ResponseEntity.status(201).body(get(user,id));
    }

    @GetMapping("/practice-sessions/{sessionId}")
    @Transactional(readOnly=true)
    public Practice get(@AuthenticationPrincipal Profile user,@PathVariable Long sessionId) {
        var attempts=db.query("""
            SELECT a.*,(SELECT h.answer_text FROM exercise_answer_history h WHERE h.attempt_id=a.id
                ORDER BY h.submitted_at,h.request_id LIMIT 1) original_answer
            FROM exercise_attempts a WHERE session_id=? AND user_id=? ORDER BY position_no
            """,(r,i)->{
            var q=parse(r.getString("question_snapshot"));
            var options=json.convertValue(q.get("options"),LessonBook.Option[].class);
            var question=new Question(r.getLong("exercise_id"),r.getInt("position_no"),q.get("kind").asText(),
                q.get("prompt").asText(),options==null?List.of():Arrays.asList(options),q.get("spec"),q.path("pointCode").asText(null));
            var submitted=r.getTimestamp("submitted_at");
            var status=r.getString("status");
            return new Attempt(question,status,r.getString("answer_text"),
                status.equals("GRADED")?parse(r.getString("feedback")):null,submitted==null?null:submitted.toInstant(),
                r.getString("request_id"),r.getString("original_answer"));
        },sessionId,user.id());
        var speaking=db.query("""
            SELECT e.sentence_ja,e.translation_zh FROM grammar_examples e
            JOIN exercise_sessions s ON s.version_id=e.version_id
            WHERE s.id=? AND s.user_id=? AND s.practice_mode='FULL' ORDER BY e.position_no LIMIT 2
            """,(r,i)->new LessonBook.Example(r.getString(1),r.getString(2)),sessionId,user.id());
        int graded=(int)attempts.stream().filter(a->a.status.equals("GRADED")).count();
        return db.query("""
            SELECT s.*,v.title,v.course_id,COALESCE(p.status,'NOT_STARTED') progress
            FROM exercise_sessions s JOIN course_versions v ON v.id=s.version_id
            LEFT JOIN learning_records p ON p.course_id=v.course_id AND p.user_id=s.user_id
            WHERE s.id=? AND s.user_id=?
            """,(r,i)->new Practice(new Brief(sessionId,r.getLong("course_id"),r.getLong("version_id"),
                r.getString("title"),r.getString("status"),graded,r.getInt("question_count"),
                r.getTimestamp("updated_at").toInstant(),r.getString("practice_mode")),attempts,r.getString("progress"),grading.available(),speaking,selection(r.getString("practice_scope"))),sessionId,user.id())
            .stream().findFirst().orElseThrow(()->new ApiFailure(RESOURCE_NOT_FOUND));
    }
}
