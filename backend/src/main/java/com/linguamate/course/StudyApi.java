package com.linguamate.course;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linguamate.auth.Accounts.Profile;
import com.linguamate.common.ApiFailure;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.security.MessageDigest;
import java.util.*;
import static com.linguamate.common.ApiFailure.Code.*;

@RestController
@RequestMapping("/api/v1")
@Transactional(readOnly=true)
public class StudyApi {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final PlanStore plans;
    private final PracticeApi practice;
    public StudyApi(JdbcTemplate db,ObjectMapper json,PlanStore plans,PracticeApi practice){
        this.db=db; this.json=json; this.plans=plans; this.practice=practice;
    }

    record Checkpoint(@NotNull @Min(0) Integer revision,@NotBlank String step,@NotNull @Positive Integer position){}
    record SkillInput(@NotNull @Min(0) Integer revision,@NotNull @Pattern(regexp="TASK|REPEAT") String step,
                      @NotNull @Positive Integer position,@NotNull @Pattern(regexp="VOICE|TEXT|NONE") String mode,
                      @NotNull Boolean assisted,@NotNull @Pattern(regexp="ANSWER|SKIP|UNRECOGNIZED") String event,
                      @Size(min=1,max=300) String answer){}
    record Result(String step,int position,String outcome,String mode,boolean assisted){}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record State(Long sessionId,Long courseId,Long versionId,int revision,String step,int position,
                 String pointCode,LessonPlan.View plan,List<Result> results){}
    record Round(long id,long course,long version,int revision,String step,int position,Integer pending,
                 int size,int repeats,LessonPlan.View plan){
        String point(String kind,int pos){
            return switch(kind){
                case "WRITTEN" -> {
                    if(pos>size) throw new ApiFailure(VALIDATION_ERROR);
                    yield plan==null?null:plan.links().get(pos-1).getFirst();
                }
                case "TASK" -> {
                    if(plan==null || pos>plan.tasks().size())throw new ApiFailure(VALIDATION_ERROR);
                    yield plan.tasks().get(pos-1).point();
                }
                case "REPEAT" -> {
                    if(plan!=null || pos>repeats)throw new ApiFailure(VALIDATION_ERROR);
                    yield null;
                }
                case "DONE" -> {
                    if(pending!=null || pos!=1)throw new ApiFailure(INVALID_STATE);
                    yield null;
                }
                default -> throw new ApiFailure(VALIDATION_ERROR);
            };
        }
    }

    private LessonPlan.View orderedPlan(long id,long v){
        var plan=plans.view(v);
        if(plan==null)return null;
        var links=db.query("""
            SELECT e.position_no FROM exercise_attempts a JOIN grammar_exercises e ON e.id=a.exercise_id
            WHERE a.session_id=? ORDER BY a.position_no
            """,(r,i)->plan.links().get(r.getInt(1)-1),id);
        return new LessonPlan.View(plan.series(),plan.lessonNo(),plan.points(),plan.words(),plan.tasks(),links);
    }

    private Round round(Profile user,long id){
        return db.query("""
            SELECT s.version_id,v.course_id,s.question_count,p.revision,p.step_kind,p.position_no,
              (SELECT LEAST(2,COUNT(*)) FROM grammar_examples e WHERE e.version_id=s.version_id) repeats,
              (SELECT MIN(a.position_no) FROM exercise_attempts a WHERE a.session_id=s.id AND a.status<>'GRADED') pending
            FROM exercise_sessions s JOIN course_versions v ON v.id=s.version_id
            LEFT JOIN study_progress p ON p.session_id=s.id WHERE s.user_id=? AND s.id=?
            """,(r,i)->{
                long v=r.getLong("version_id");
                Integer pending=r.getObject("pending",Integer.class);
                String step=r.getString("step_kind");
                int pos=r.getInt("position_no");
                if(step==null){
                    step=pending==null?"DONE":"WRITTEN";
                    pos=pending==null?1:pending;
                }
                return new Round(id,r.getLong("course_id"),v,r.getInt("revision"),step,pos,pending,
                    r.getInt("question_count"),r.getInt("repeats"),orderedPlan(id,v));
            },user.id(),id).stream().findFirst().orElseThrow(()->new ApiFailure(RESOURCE_NOT_FOUND));
    }

    @GetMapping("/me/study-progress")
    public ResponseEntity<State> latest(@AuthenticationPrincipal Profile user){
        var ids=db.queryForList("""
            SELECT s.id FROM exercise_sessions s LEFT JOIN study_progress p ON p.session_id=s.id
            WHERE s.user_id=? AND (s.status='IN_PROGRESS' OR p.step_kind<>'DONE')
            ORDER BY GREATEST(s.updated_at,COALESCE(p.updated_at,s.updated_at)) DESC,s.id DESC LIMIT 1
            """,Long.class,user.id());
        return ids.isEmpty()?ResponseEntity.noContent().build():ResponseEntity.ok(progress(user,ids.getFirst()));
    }

    @GetMapping("/practice-sessions/{sessionId}/progress")
    public State progress(@AuthenticationPrincipal Profile user,@PathVariable Long sessionId){
        Round a=round(user,sessionId);
        var results=db.query("""
            SELECT * FROM (
              SELECT t.position_no,k.repeat_no,k.outcome,k.input_mode,k.assisted,
                     ROW_NUMBER() OVER(PARTITION BY k.task_code,k.repeat_no ORDER BY k.id DESC) rn
              FROM skill_attempts k LEFT JOIN skill_tasks t ON t.version_id=k.version_id AND t.task_code=k.task_code
              WHERE k.session_id=?
            ) ranked WHERE rn=1 ORDER BY position_no,repeat_no
            """,(r,i)->new Result(r.getObject(2)==null?"TASK":"REPEAT",r.getInt(1)+r.getInt(2),
                r.getString(3),r.getString(4),r.getBoolean(5)),sessionId);
        return new State(a.id,a.course,a.version,a.revision,a.step,a.position,a.point(a.step,a.position),a.plan,results);
    }

    private State save(Profile user,Round a,int revision,String step,int pos){
        if(revision!=a.revision)throw new ApiFailure(INVALID_STATE);
        a.point(step,pos);
        db.update("""
            INSERT INTO study_progress(session_id,user_id,version_id,revision,step_kind,position_no)
            VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE revision=revision+1,step_kind=?,position_no=?
            """,a.id,user.id(),a.version,revision+1,step,pos,step,pos);
        return progress(user,a.id);
    }

    @Transactional
    @PutMapping("/practice-sessions/{sessionId}/progress")
    public State checkpoint(@AuthenticationPrincipal Profile user,@PathVariable Long sessionId,
                            @Valid @RequestBody Checkpoint body){
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,user.id());
        return save(user,round(user,sessionId),body.revision,body.step,body.position);
    }

    @Transactional
    @PostMapping("/practice-sessions/{sessionId}/skill-attempts")
    public State submit(@AuthenticationPrincipal Profile user,@PathVariable Long sessionId,
                        @RequestHeader(value="Idempotency-Key",required=false) String key,
                        @Valid @RequestBody SkillInput b) throws Exception {
        practice.lock(user,key);
        Round a=round(user,sessionId);
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(b));
        var previous=db.query("SELECT session_id,fingerprint FROM skill_attempts WHERE user_id=? AND request_id=?",
            (r,i)->r.getLong(1)==sessionId && MessageDigest.isEqual(digest,r.getBytes(2)),user.id(),key);
        if(!previous.isEmpty()){
            if(!previous.getFirst())throw new ApiFailure(IDEMPOTENCY_CONFLICT);
            return progress(user,sessionId);
        }
        if(a.revision!=b.revision)throw new ApiFailure(INVALID_STATE);
        String point=a.point(b.step,b.position);
        boolean answer=b.event.equals("ANSWER");
        if(answer ? b.mode.equals("NONE") || b.answer==null || b.answer.isBlank()
                  : !b.mode.equals("NONE") || b.answer!=null)throw new ApiFailure(VALIDATION_ERROR);
        var task=point==null?null:a.plan.tasks().get(b.position-1);
        String outcome=b.event.equals("SKIP")?"SKIPPED":"UNRECOGNIZED";
        if(answer){
            String accepted=task==null
                ?db.queryForObject("SELECT JSON_ARRAY(sentence_ja) FROM grammar_examples WHERE version_id=? AND position_no=?",
                    String.class,a.version,b.position)
                :db.queryForObject("SELECT accepted FROM skill_tasks WHERE version_id=? AND task_code=?",String.class,a.version,task.code());
            boolean correct=SentenceRules.accepts(json.createObjectNode().set("answers",json.readTree(accepted)),b.answer);
            outcome=correct?"PASSED":"WRONG";
            if(task!=null){
                String skill=task.skill()==LessonPlan.Skill.SPEAKING && b.mode.equals("TEXT")?"WRITING":task.skill().name();
                int pass=correct&&!b.assisted?1:0;
                db.update("""
                    INSERT INTO grammar_mastery(user_id,version_id,point_code,skill,evaluated,independent_passes)
                    VALUES(?,?,?,?,1,?) ON DUPLICATE KEY UPDATE evaluated=evaluated+1,independent_passes=independent_passes+?
                    """,user.id(),a.version,point,skill,pass,pass);
            }
        }
        db.update("""
            INSERT INTO skill_attempts(session_id,user_id,version_id,request_id,fingerprint,revision,task_code,repeat_no,input_mode,assisted,outcome)
            VALUES(?,?,?,?,?,?,?,?,?,?,?)
            """,sessionId,user.id(),a.version,key,digest,b.revision,task==null?null:task.code(),
            task==null?b.position:null,b.mode,b.assisted,outcome);
        if(outcome.equals("WRONG")||outcome.equals("UNRECOGNIZED"))return save(user,a,b.revision,b.step,b.position);
        if(b.position<(task==null?a.repeats:a.plan.tasks().size()))return save(user,a,b.revision,b.step,b.position+1);
        return save(user,a,b.revision,a.pending==null?"DONE":"WRITTEN",a.pending==null?1:a.pending);
    }

    @GetMapping("/practice-sessions/{sessionId}/assets/{assetCode}")
    public ResponseEntity<byte[]> asset(@AuthenticationPrincipal Profile user,@PathVariable Long sessionId,
                                        @PathVariable String assetCode){
        return db.query("""
            SELECT m.mime,m.payload FROM media_assets m JOIN exercise_sessions s ON s.version_id=m.version_id
            WHERE s.id=? AND s.user_id=? AND m.asset_code=?
            """,(r,i)->ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(r.getString(1)))
            .body(r.getBytes(2)),sessionId,user.id(),assetCode).stream().findFirst()
            .orElseThrow(()->new ApiFailure(RESOURCE_NOT_FOUND));
    }
}
