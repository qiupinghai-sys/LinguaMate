package com.linguamate.course;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;
import static com.linguamate.course.LessonPlan.*;

@Repository
class PlanStore {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    PlanStore(JdbcTemplate db,ObjectMapper json){ this.db=db; this.json=json; }

    private record Identity(String spelling,String reading,String sense) {}
    private static Identity identity(Word w){return new Identity(w.spelling(),w.reading(),w.sense());}

    void validate(LessonBook book) {
        Map<String,Identity> codes=new HashMap<>();
        Map<Identity,String> meanings=new HashMap<>();
        for(var lesson:book.lessons()){
            LessonPlan p=lesson.plan();
            if(p==null)continue;
            if(!db.queryForList("""
                SELECT c.code FROM lesson_plans p JOIN course_versions v ON v.id=p.version_id
                JOIN grammar_courses c ON c.id=v.course_id WHERE v.status='PUBLISHED'
                AND p.series=? AND p.lesson_no=? AND c.code<>?
                """,String.class,p.series(),p.lessonNo(),lesson.code()).isEmpty())
                throw new IllegalArgumentException("Lesson number already in use: "+p.lessonNo());
            for(Word w:p.words()){
                Identity id=identity(w);
                if(!id.equals(codes.computeIfAbsent(w.code(),k->id)) ||
                   !w.code().equals(meanings.computeIfAbsent(id,k->w.code())))
                    throw new IllegalArgumentException("Inconsistent word: "+w.code());
            }
        }
        // Both preview and commit must reject reuse of a code for a different sense.
        codes.forEach((key,id)->{
            var conflicts=db.queryForList("""
                SELECT word_code FROM vocabulary WHERE (word_code=? OR (spelling=? AND reading=? AND sense=?))
                AND NOT (word_code=? AND spelling=? AND reading=? AND sense=?)
                """,String.class,key,id.spelling,id.reading,id.sense,key,id.spelling,id.reading,id.sense);
            if(!conflicts.isEmpty())throw new IllegalArgumentException("Existing word differs: "+key);
        });
    }

    void save(long v,LessonPlan plan){
        if(plan==null)return;
        db.update("INSERT INTO lesson_plans(version_id,series,lesson_no) VALUES(?,?,?)",v,plan.series(),plan.lessonNo());
        int n=0;
        for(var p:plan.points()){
            db.update("INSERT INTO grammar_points(point_code) VALUES(?) ON DUPLICATE KEY UPDATE point_code=point_code",p.code());
            db.update("INSERT INTO lesson_grammar_points VALUES(?,?,?,?,?,?,?,?)",
                v,p.code(),++n,p.title(),p.tier().name(),p.difficulty(),p.goal(),p.explanation());
        }
        n=0;
        for(var w:plan.words()){
            db.update("INSERT INTO vocabulary VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE word_code=word_code",
                w.code(),w.spelling(),w.reading(),w.sense());
            var actual=db.queryForObject("SELECT spelling,reading,sense FROM vocabulary WHERE word_code=? FOR SHARE",
                (r,i)->new Identity(r.getString(1),r.getString(2),r.getString(3)),w.code());
            if(!identity(w).equals(actual))throw new IllegalArgumentException("Word changed: "+w.code());
            db.update("INSERT INTO lesson_vocabulary VALUES(?,?,?,?)",v,w.code(),++n,w.meaning());
        }
        n=0;
        for(var a:plan.assets())
            db.update("INSERT INTO media_assets VALUES(?,?,?,?,?,?,?)",v,a.code(),++n,a.mime(),a.source(),a.license(),a.bytes());
        n=0;
        for(var t:plan.tasks()){
            try {
                db.update("INSERT INTO skill_tasks VALUES(?,?,?,?,?,?,?,?)",
                    v,t.code(),++n,t.point(),t.skill().name(),t.prompt(),t.asset(),json.writeValueAsString(t.accepted()));
            } catch(JsonProcessingException e){throw new IllegalArgumentException(e);}
        }
        var ids=db.queryForList("SELECT id FROM grammar_exercises WHERE version_id=? ORDER BY position_no",Long.class,v);
        for(int i=0;i<ids.size();i++){
            int priority=0;
            for(String point:plan.links().get(i))
                db.update("INSERT INTO exercise_grammar_points VALUES(?,?,?,?)",v,ids.get(i),point,++priority);
        }
    }

    View view(long v){
        var header=db.query("SELECT series,lesson_no FROM lesson_plans WHERE version_id=?",
            (r,i)->new Header(r.getString(1),r.getInt(2)),v);
        if(header.isEmpty())return null;
        var h=header.getFirst();
        var points=db.query("SELECT * FROM lesson_grammar_points WHERE version_id=? ORDER BY position_no",
            (r,i)->new Point(r.getString("point_code"),r.getString("title"),Tier.valueOf(r.getString("tier")),
                r.getInt("difficulty"),r.getString("goal"),r.getString("explanation")),v);
        var words=db.query("""
            SELECT w.*,l.meaning FROM lesson_vocabulary l JOIN vocabulary w USING(word_code)
            WHERE l.version_id=? ORDER BY l.position_no
            """,(r,i)->new Word(r.getString("word_code"),r.getString("spelling"),r.getString("reading"),
                r.getString("sense"),r.getString("meaning")),v);
        var tasks=db.query("""
            SELECT task_code,point_code,skill,prompt,asset_code FROM skill_tasks WHERE version_id=? ORDER BY position_no
            """,(r,i)->new Cue(r.getString(1),r.getString(2),Skill.valueOf(r.getString(3)),r.getString(4),r.getString(5)),v);
        Map<Long,List<String>> groups=new LinkedHashMap<>();
        db.query("""
            SELECT l.exercise_id,l.point_code FROM exercise_grammar_points l
            JOIN grammar_exercises e ON e.id=l.exercise_id WHERE l.version_id=? ORDER BY e.position_no,l.priority_no
            """,r->{groups.computeIfAbsent(r.getLong(1),ignored->new ArrayList<>()).add(r.getString(2));},v);
        return new View(h.series,h.number,points,words,tasks,List.copyOf(groups.values()));
    }
    private record Header(String series,int number) {}

    LessonPlan history(long v){
        var publicView=view(v);
        if(publicView==null)return null;
        var assets=db.query("SELECT * FROM media_assets WHERE version_id=? ORDER BY position_no",
            (r,i)->new Asset(r.getString("asset_code"),r.getString("mime"),r.getString("source_note"),
                r.getString("license_note"),Base64.getEncoder().encodeToString(r.getBytes("payload"))),v);
        var tasks=db.query("SELECT accepted FROM skill_tasks WHERE version_id=? ORDER BY position_no",(r,i)->{
            var t=publicView.tasks().get(i);
            try{
                return new Task(t.code(),t.point(),t.skill(),t.prompt(),t.asset(),
                    json.readerForListOf(String.class).readValue(r.getString(1)));
            }catch(JsonProcessingException e){throw new IllegalStateException(e);}
        },v);
        return new LessonPlan(publicView.series(),publicView.lessonNo(),publicView.points(),publicView.words(),
            assets,tasks,publicView.links());
    }
}
