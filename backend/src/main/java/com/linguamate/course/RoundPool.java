package com.linguamate.course;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.linguamate.common.ApiFailure;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;
import static com.linguamate.common.ApiFailure.Code.*;

@Service
class RoundPool {
    record Request(@NotNull @Positive Long versionId,@Pattern(regexp="FULL|SHORT|SKILL|TEST") String mode,
                   @Pattern(regexp="[A-Za-z0-9_-]{1,64}") String pointCode,
                   @Pattern(regexp="GRAMMAR|READING|WRITING") String skill,
                   @Min(1) @Max(3) Integer difficulty,Integer size){
        String kind(){return mode==null?"FULL":mode;}
        int limit(){return kind().equals("TEST")||kind().equals("FULL")?10:size==null?5:size;}
        String scope(){
            if(Set.of("FULL","TEST").contains(kind())){
                if(pointCode!=null||skill!=null||difficulty!=null||size!=null&&(!kind().equals("TEST")||size!=10))
                    throw new ApiFailure(VALIDATION_ERROR);
                return kind();
            }
            if(limit()<3||limit()>5||kind().equals("SKILL")&&skill==null)throw new ApiFailure(VALIDATION_ERROR);
            return String.join(":",kind(),Objects.toString(pointCode,""),Objects.toString(skill,""),
                Objects.toString(difficulty,""),Integer.toString(limit()));
        }
    }
    private final JdbcTemplate db;
    private final ObjectMapper json;
    RoundPool(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}
    record Item(long id,ObjectNode snapshot,int priority){}
    private JsonNode parse(String text){
        try{return json.readTree(text);}
        catch(java.io.IOException e){throw new IllegalStateException(e);}
    }
    long create(long user,Request req,String key){
        List<Item> pool=db.query("""
          SELECT e.id,JSON_OBJECT('kind',kind,'prompt',prompt_text,'options',options_json,'answers',answer_key,
            'gradingMode',grading_mode,'rubric',rubric,'explanation',explanation,'ruleVersion',1,
            'bankPosition',e.position_no,'pointCode',p.point_code,'spec',spec) snapshot,
            (SELECT a.feedback FROM exercise_attempts a WHERE a.exercise_id=e.id AND a.user_id=?
             ORDER BY a.id DESC LIMIT 1) previous
          FROM grammar_exercises e LEFT JOIN exercise_grammar_points p ON p.exercise_id=e.id AND p.priority_no=1
          WHERE e.version_id=? ORDER BY e.position_no
          """,(r,i)->{
            ObjectNode q=(ObjectNode)parse(r.getString("snapshot"));
            if(!q.hasNonNull("spec"))q.remove("spec");
            String previous=r.getString("previous");
            return new Item(r.getLong("id"),q,previous==null?0:parse(previous).path("correct").asBoolean()?2:1);
          },user,req.versionId);
        boolean full=req.kind().equals("FULL"),test=req.kind().equals("TEST");
        pool.removeIf(item->{
            var q=item.snapshot;
            var spec=q.path("spec");
            return test!=spec.path("exam").asBoolean(false)
                ||req.pointCode!=null&&!req.pointCode.equals(q.path("pointCode").asText())
                ||req.skill!=null&&!req.skill.equals(spec.path("skill").asText())
                ||req.difficulty!=null&&req.difficulty!=spec.path("difficulty").asInt();
        });
        if(pool.isEmpty()||test&&pool.size()<10||full&&pool.size()<3)throw new ApiFailure(INVALID_STATE);
        if(!full){
            Collections.shuffle(pool);
            pool.sort(Comparator.comparingInt(Item::priority));
        }
        var selected=pool.subList(0,Math.min(req.limit(),pool.size()));
        db.update("""
            INSERT INTO exercise_sessions(user_id,version_id,request_id,status,question_count,practice_mode,practice_scope)
            VALUES(?,?,?,'IN_PROGRESS',?,?,?)
            """,user,req.versionId,key,selected.size(),req.kind(),req.scope());
        long id=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        int pos=0;
        for(Item item:selected){
            var q=item.snapshot;
            if(!full||q.has("spec")){
                List<JsonNode> options=new ArrayList<>();
                q.path("options").forEach(options::add);
                Collections.shuffle(options);
                q.set("options",json.createArrayNode().addAll(options));
            }
            db.update("""
                INSERT INTO exercise_attempts(session_id,user_id,version_id,exercise_id,position_no,question_snapshot,status)
                VALUES(?,?,?,?,?,?,'UNANSWERED')
                """,id,user,req.versionId,item.id,++pos,q.toString());
        }
        return id;
    }
}
