package com.linguamate.course;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.*;
import jakarta.validation.Validator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import static com.linguamate.course.LessonBook.*;

@Service
public class LessonImporter {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Validator validator;

    private final PlanStore plans;
    public LessonImporter(JdbcTemplate db, ObjectMapper mapper, Validator validator,PlanStore plans) {
        this.plans=plans;
        this.db=db;
        this.json=mapper.copy().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        this.validator=validator;
    }

    LessonBook parse(String source) {
        try {
            var book=json.readValue(source,LessonBook.class);
            var errors=validator.validate(book);
            if (!errors.isEmpty()) throw new IllegalArgumentException(errors.iterator().next().getPropertyPath().toString());
            book.check();
            return book;
        } catch(JsonProcessingException e) {throw new IllegalArgumentException("Invalid lesson JSON", e);}
    }

    private String encode(Object value) {
        try {return json.writeValueAsString(value);}
        catch(JsonProcessingException e) {throw new IllegalArgumentException(e);}
    }

    @Transactional
    public List<String> run(String source, boolean publish) {
        var book=parse(source);
        plans.validate(book);
        List<String> changes=new ArrayList<>();
        for(var s: book.scenes()) {
            var existing=db.query("SELECT * FROM conversation_scenarios WHERE code=?",
                (r,i)->new Scene(s.code(),r.getString("title"),r.getString("role_prompt")),s.code());
            if (existing.isEmpty()) {
                changes.add("NEW scene "+s.code());
                if(publish) db.update("INSERT INTO conversation_scenarios(code,title,role_prompt,enabled) VALUES(?,?,?,true)",
                    s.code(),s.title(),s.role());
            } else if(!existing.getFirst().equals(s)) {
                throw new IllegalArgumentException("Scene already exists with different content: "+s.code());
            }
        }
        for(var l:book.lessons()) {
            if(publish) db.update("INSERT INTO grammar_courses(code) VALUES(?) ON DUPLICATE KEY UPDATE id=id",l.code());
            var courses=db.queryForList("SELECT id FROM grammar_courses WHERE code=?"+(publish?" FOR UPDATE":""),Long.class,l.code());
            long course=courses.isEmpty()?0:courses.getFirst();
            var versions=db.queryForList("SELECT version_no FROM course_versions WHERE course_id=? ORDER BY version_no DESC",Integer.class,course);
            int last=versions.isEmpty()?0:versions.getFirst();
            var previous=read(course,last);
            if(l.version()==last && l.equals(previous)) {
                changes.add("UNCHANGED "+l.code()+" v"+last);
                continue;
            }
            if(l.version()<=last) throw new IllegalArgumentException("Increment version for "+l.code());
            changes.add((last==0?"NEW ":"UPDATE ")+l.code()+" v"+last+" -> v"+l.version()
                +" ("+l.questions().size()+" questions) "+diff(previous,l)
                +(l.plan()==null?"":" ["+l.level()+" #"+l.plan().lessonNo()+", "+l.plan().points().size()
                    +" points, "+l.plan().words().size()+" words, "+l.plan().tasks().size()+" tasks]"));
            if(publish) save(course,l);
        }
        return changes;
    }

    private String diff(Lesson before,Lesson after) {
        if(before==null) return after.title();
        JsonNode old=json.valueToTree(before), now=json.valueToTree(after);
        var fields=new ArrayList<String>();
        now.fieldNames().forEachRemaining(k->{if(!now.get(k).equals(old.get(k))) fields.add(k);});
        if(before.plan()!=null && after.plan()==null && !fields.contains("plan"))fields.add("plan");
        return String.join(", ",fields);
    }

    private void save(long course,Lesson l) {
        db.update("UPDATE course_versions SET status='ARCHIVED' WHERE course_id=? AND status='PUBLISHED'",course);
        db.update("""
            INSERT INTO course_versions(course_id,version_no,title,jlpt_level,category,summary,connection_rule,
              explanation_zh,usage_notes,common_errors,comparison,status,published_at)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,'PUBLISHED',CURRENT_TIMESTAMP(3))
            """,course,l.version(),l.title(),l.level(),l.category(),l.summary(),l.connection(),
            l.explanation(),l.usage(),l.commonErrors(),l.comparison());
        long version=db.queryForObject("SELECT id FROM course_versions WHERE course_id=? AND version_no=?",Long.class,course,l.version());
        int pos=0;
        for(var e:l.examples()) db.update("""
            INSERT INTO grammar_examples(version_id,position_no,sentence_ja,translation_zh) VALUES(?,?,?,?)
            """,version,++pos,e.japanese(),e.chinese());
        pos=0;
        for(var q:l.questions()){
            String columns="version_id,position_no,kind,prompt_text,options_json,answer_key,grading_mode,rubric,explanation";
            var values=new ArrayList<Object>(List.of(version,++pos,q.kind().name(),q.prompt(),encode(q.options()),encode(q.answers()),
                q.gradingMode().name(),q.rubric(),q.explanation()));
            if(q.spec()!=null){
                columns+=",spec";
                values.add(encode(q.spec()));
            }
            db.update("INSERT INTO grammar_exercises("+columns+") VALUES("+String.join(",",Collections.nCopies(values.size(),"?"))+")",values.toArray());
        }
        pos=0;
        plans.save(version,l.plan());
        for(var code:l.scenes()) db.update("""
            INSERT INTO course_scenarios(version_id,scenario_id,priority_no)
            VALUES(?,(SELECT id FROM conversation_scenarios WHERE code=?),?)
            """,version,code,++pos);
    }

    private ExerciseSpec spec(String raw){
        if(raw==null)return null;
        try{return json.readValue(raw,ExerciseSpec.class);}
        catch(JsonProcessingException e){throw new IllegalStateException(e);}
    }

    private <T> List<T> list(String raw,Class<T> type) {
        if(raw==null) return List.of();
        try {return json.readerForListOf(type).readValue(raw);}
        catch(JsonProcessingException e) {throw new IllegalStateException("Invalid stored exercise",e);}
    }

    @Transactional(readOnly=true)
    public Lesson history(String code,int version) {
        return read(db.queryForObject("SELECT id FROM grammar_courses WHERE code=?",Long.class,code),version);
    }

    private Lesson read(long course,int number) {
        if(number==0) return null;
        return db.queryForObject("""
            SELECT c.code,v.* FROM grammar_courses c JOIN course_versions v ON v.course_id=c.id
            WHERE c.id=? AND v.version_no=?
            """,(r,i)->{
            long id=r.getLong("id");
            var scenes=db.queryForList("""
                SELECT s.code FROM course_scenarios cs JOIN conversation_scenarios s ON s.id=cs.scenario_id
                WHERE cs.version_id=? ORDER BY cs.priority_no
                """,String.class,id);
            var examples=db.query("SELECT * FROM grammar_examples WHERE version_id=? ORDER BY position_no",
                (e,n)->new Example(e.getString("sentence_ja"),e.getString("translation_zh")),id);
            var questions=db.query("SELECT * FROM grammar_exercises WHERE version_id=? ORDER BY position_no",
                (q,n)->new Question(Kind.valueOf(q.getString("kind")),q.getString("prompt_text"),
                  list(q.getString("options_json"),Option.class),list(q.getString("answer_key"),String.class),
                  Mode.valueOf(q.getString("grading_mode")),q.getString("rubric"),q.getString("explanation"),spec(q.getString("spec"))),id);
            return new Lesson(r.getString("code"),number,r.getString("title"),r.getString("jlpt_level"),
              r.getString("category"),r.getString("summary"),r.getString("connection_rule"),r.getString("explanation_zh"),
              r.getString("usage_notes"),r.getString("common_errors"),r.getString("comparison"),scenes,examples,questions,plans.history(id));
        },course,number);
    }
}
