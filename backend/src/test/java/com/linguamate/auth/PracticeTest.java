package com.linguamate.auth;

import com.linguamate.TestDatabaseGuard;
import com.linguamate.course.LessonImporter;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ContextConfiguration(initializers=TestDatabaseGuard.class)
@Transactional
class PracticeTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired LessonImporter importer;

    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;
    String tokenFor(MockHttpSession device) throws Exception {
        return json.readTree(mvc.perform(get("/api/v1/auth/csrf").session(device))
            .andReturn().getResponse().getContentAsByteArray()).get("token").asText();
    }

    @Test void testRoundAfterLoginAndUpgrade() throws Exception {
        bank(17,3);
        mvc.perform(get(url).session(s)).andExpect(jsonPath("$.examSize").value(10))
            .andExpect(jsonPath("$.poolSkills.length()").value(2));
        String original=version;
        var data=json.readTree(draw("TEST","exam","").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsByteArray());
        String id=data.at("/session/id").asText();
        practice="/api/v1/practice-sessions/"+id;
        ids=new java.util.ArrayList<>();
        for(var a:data.get("attempts"))ids.add(a.at("/question/id").asLong());
        answer(0,"たいです","answer-0").andExpect(status().isOk());
        draw("TEST","continue","").andExpect(status().isOk()).andExpect(jsonPath("$.session.id").value(id));
        String password=java.util.UUID.randomUUID().toString();
        db.update("UPDATE users SET password_hash=? WHERE email='practice@example.invalid'",encoder.encode(password));
        s.invalidate();
        var device=new MockHttpSession();
        s=(MockHttpSession)mvc.perform(post("/api/v1/auth/login").session(device)
            .header("X-CSRF-Token",tokenFor(device)).contentType("application/json")
            .content(json.createObjectNode().put("email","practice@example.invalid").put("password",password).toString()))
            .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
        csrf=tokenFor(s);
        bank(17,4);
        var latest=version;
        version=original;
        draw("TEST","old","").andExpect(jsonPath("$.code").value("VERSION_CHANGED"));
        mvc.perform(get("/api/v1/me/study-progress").session(s)).andExpect(jsonPath("$.sessionId").value(id))
            .andExpect(jsonPath("$.position").value(2)).andExpect(jsonPath("$.versionId").value(original));
        for(int i=1;i<10;i++)answer(i,"たいです","answer-"+i).andExpect(status().isOk())
            .andExpect(jsonPath("$.feedback.correct").value(true));
        send(url+"/complete","finish","{\"sessionId\":\""+id+"\"}").andExpect(status().isOk());
        version=latest;
        draw("TEST","latest","").andExpect(status().isCreated());
        mvc.perform(get(practice).session(s)).andExpect(jsonPath("$.session.gradedCount").value(10))
            .andExpect(jsonPath("$.session.versionId").value(original)).andExpect(jsonPath("$.attempts[0].answer").value("たいです"));
    }

    @Test void independentScoring() throws Exception {
        bank(2,3);
        var data=json.readTree(draw("SHORT","mini","").andReturn().getResponse().getContentAsByteArray());
        String id=data.at("/session/id").asText();
        String path="/api/v1/practice-sessions/"+id;
        var first=data.at("/attempts/0/question");
        String wrong=first.get("kind").asText().equals("SINGLE")?"b":"プル";
        String right=wrong.equals("b")?"a":"ﾌﾟｰﾙ";
        var body=json.createObjectNode().put("questionId",first.get("id").asText()).put("answer",wrong);
        for(int i=0;i<2;i++)send(path+"/answers","initial",body.toString()).andExpect(status().isOk())
            .andExpect(jsonPath("$.feedback.correct").value(false));
        body.put("answer",right).put("replaces","initial");
        send(path+"/answers","repair",body.toString()).andExpect(status().isOk())
            .andExpect(jsonPath("$.feedback.correct").value(true)).andExpect(jsonPath("$.originalAnswer").value(wrong));
        var second=json.createObjectNode().put("questionId",data.at("/attempts/1/question/id").asText())
            .put("answer",right.equals("a")?"プール":"a");
        send(path+"/answers","second",second.toString()).andExpect(status().isOk())
            .andExpect(jsonPath("$.feedback.correct").value(true));
        mvc.perform(get(path).session(s)).andExpect(jsonPath("$.session.status").value("COMPLETED"));
        send(url+"/complete","notfull","{\"sessionId\":\""+id+"\"}").andExpect(status().isConflict());
        assertThat(db.queryForObject("SELECT evaluated FROM grammar_mastery WHERE version_id=?",Integer.class,version)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT independent_passes FROM grammar_mastery WHERE version_id=?",Integer.class,version)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM error_records WHERE version_id=?",Integer.class,version)).isOne();
    }

    void bank(int count,int number) throws Exception {
        var book=json.readTree(Files.readString(Path.of("../content/n5.json")));
        var lesson=(com.fasterxml.jackson.databind.node.ObjectNode)book.at("/lessons/0");
        var plan=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(Files.readString(Path.of("src/test/resources/phase2-plan.json")));
        var links=plan.putArray("links");
        var all=json.readTree(Files.readString(Path.of("src/test/resources/phase4-pool.json")));
        var questions=lesson.putArray("questions");
        for(int i=0;i<count;i++){
            questions.add(all.get(i));
            links.addArray().add(i==6?"hoshii":"tai");
        }
        lesson.put("version",number).set("plan",plan);
        importer.run(book.toString(),true);
        assertThat(importer.run(book.toString(),false)).allMatch(v->v.startsWith("UNCHANGED"));
        version=db.queryForObject("SELECT id FROM course_versions WHERE live_course_id=(SELECT id FROM grammar_courses WHERE code='n5-tai')",String.class);
    }
    org.springframework.test.web.servlet.ResultActions draw(String mode,String key,String more) throws Exception {
        return send(url+"/practice-sessions",key,"{\"versionId\":\""+version+"\",\"mode\":\""+mode+"\""+more+"}");
    }
    @Test void poolScopes() throws Exception {
        bank(2,3);
        draw("SHORT","two","").andExpect(status().isCreated()).andExpect(jsonPath("$.attempts.length()").value(2));
        draw("TEST","missing","").andExpect(status().isConflict());
        bank(17,4);
        var first=draw("SHORT","short",",\"pointCode\":\"tai\"").andExpect(status().isCreated())
            .andExpect(jsonPath("$.attempts.length()").value(5)).andExpect(jsonPath("$.speaking.length()").value(0))
            .andReturn().getResponse().getContentAsByteArray();
        var snapshot=json.readTree(first);
        var seen=new java.util.HashSet<String>();
        for(var a:snapshot.get("attempts")){
            assertThat(seen.add(a.at("/question/id").asText())).isTrue();
            assertThat(a.at("/question/pointCode").asText()).isEqualTo("tai");
            assertThat(a.at("/question/spec/exam").asBoolean()).isFalse();
        }
        var resumed=draw("SHORT","resume",",\"pointCode\":\"tai\"").andExpect(status().isOk()).andReturn().getResponse();
        assertThat(json.readTree(resumed.getContentAsByteArray())).isEqualTo(snapshot);
        draw("TEST","short","").andExpect(status().isConflict());
        draw("TEST","test","").andExpect(status().isCreated()).andExpect(jsonPath("$.attempts.length()").value(10))
          .andExpect(jsonPath("$.attempts[0].question.spec.exam").value(true));
        draw("SKILL","one",",\"skill\":\"WRITING\"").andExpect(status().isCreated()).andExpect(jsonPath("$.attempts.length()").value(1));
        draw("SHORT","too-long",",\"size\":11").andExpect(status().isBadRequest());
    }

    @Test void studyAcrossDevices() throws Exception {
        var original=publishPlan();
        String id=json.readTree(start("plan").andExpect(status().isCreated()).andReturn().getResponse()
            .getContentAsByteArray()).at("/session/id").asText();
        String root="/api/v1/practice-sessions/"+id;
        String checkpoint="{\"revision\":0,\"step\":\"TASK\",\"position\":1}";
        mvc.perform(put(root+"/progress").session(s).header("X-CSRF-Token",csrf).contentType("application/json").content(checkpoint))
            .andExpect(status().isOk()).andExpect(jsonPath("$.pointCode").value("hoshii"));
        var other=login("other-study@example.invalid");
        mvc.perform(get(root+"/progress").session(other)).andExpect(status().isNotFound());
        mvc.perform(get(root+"/assets/audio").session(other)).andExpect(status().isNotFound());
        mvc.perform(get(root+"/assets/audio").session(s)).andExpect(status().isOk()).andExpect(content().contentType("audio/wav"));
        String body="""
            {"revision":1,"step":"TASK","position":1,"mode":"TEXT","assisted":false,"event":"ANSWER","answer":"水"}
            """;
        String path=root+"/skill-attempts";
        for(int i=0;i<2;i++)send(path,"heard",body).andExpect(status().isOk())
            .andExpect(jsonPath("$.results[0].outcome").value("PASSED")).andExpect(jsonPath("$.revision").value(2));
        send(path,"heard",body.replace("水","茶")).andExpect(status().isConflict());
        send(path,"late",body).andExpect(status().isConflict());
        String failed="""
            {"revision":2,"step":"TASK","position":2,"mode":"NONE","assisted":false,"event":"UNRECOGNIZED"}
            """;
        send(path,"mic",failed).andExpect(status().isOk()).andExpect(jsonPath("$.results[1].outcome").value("UNRECOGNIZED"));
        var update=json.readTree(original);
        ((com.fasterxml.jackson.databind.node.ObjectNode)update.at("/lessons/12")).put("version",2);
        ((com.fasterxml.jackson.databind.node.ObjectNode)update.at("/lessons/12/plan/tasks/1")).put("prompt","新しい問題");
        importer.run(update.toString(),true);
        var device=new MockHttpSession();
        device.setAttribute(AuthSecurity.KEY,s.getAttribute(AuthSecurity.KEY));
        mvc.perform(get("/api/v1/me/study-progress").session(device)).andExpect(status().isOk())
            .andExpect(jsonPath("$.versionId").value(version)).andExpect(jsonPath("$.pointCode").value("tai"))
            .andExpect(jsonPath("$.plan.tasks[1].prompt").value("希望を伝えよう"))
            .andExpect(jsonPath("$.position").value(2)).andExpect(jsonPath("$.revision").value(3));
        String typed="""
            {"revision":3,"step":"TASK","position":2,"mode":"TEXT","assisted":true,"event":"ANSWER","answer":"水を飲みたいです"}
            """;
        send(path,"typed",typed).andExpect(status().isOk()).andExpect(jsonPath("$.step").value("WRITTEN"));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM skill_attempts WHERE session_id=?",Integer.class,id)).isEqualTo(3);
        assertThat(db.queryForObject("SELECT independent_passes FROM grammar_mastery WHERE version_id=? AND skill='WRITING'",Integer.class,version)).isZero();
        assertThat(db.queryForObject("SELECT SUM(evaluated) FROM grammar_mastery WHERE version_id=?",Integer.class,version)).isEqualTo(2);
    }

    final com.fasterxml.jackson.databind.ObjectMapper json=new com.fasterxml.jackson.databind.ObjectMapper();
    String publishPlan() throws Exception {
        var book=json.readTree(Files.readString(Path.of("../content/starter.json")));
        int i=0;
        for(var lesson:book.get("lessons")){
            var row=(com.fasterxml.jackson.databind.node.ObjectNode)lesson;
            row.put("level","N5");
            if(++i==13)row.set("plan",json.readTree(Files.readString(Path.of("src/test/resources/phase2-plan.json"))));
        }
        String source=book.toString();
        importer.run(source,true);
        Long course=db.queryForObject("SELECT id FROM grammar_courses WHERE code='starter-13'",Long.class);
        url=BASE+"/"+course;
        version=db.queryForObject("SELECT id FROM course_versions WHERE live_course_id=?",String.class,course);
        return source;
    }

    @Test void structuredCatalog() throws Exception {
        var source=publishPlan();
        for(boolean commit:new boolean[]{false,true})
            assertThat(importer.run(source,commit)).hasSize(25).allMatch(x->x.startsWith("UNCHANGED "));
        var list=mvc.perform(get(BASE).session(s).param("size","50").param("category","初級Ⅰ").param("level","N5"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(25)).andReturn().getResponse();
        int i=0;
        for(var item:json.readTree(list.getContentAsByteArray()).get("items"))
            assertThat(item.get("code").asText()).isEqualTo("starter-%02d".formatted(++i));
        var detail=mvc.perform(get(url).session(s)).andExpect(jsonPath("$.plan.points.length()").value(2))
            .andReturn().getResponse().getContentAsString();
        assertThat(detail).doesNotContain("accepted","base64");
        mvc.perform(get(url+"/words").session(s)).andExpect(status().isOk());
        mvc.perform(get(url+"/units/tai").session(s)).andExpect(status().isOk());
        var bad=source.replace("\"asset\":\"audio\"","\"asset\":\"missing\"").replace("starter-01","never-created");
        org.assertj.core.api.Assertions.assertThatThrownBy(()->importer.run(bad,true))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Missing reference");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM grammar_courses WHERE code='never-created'",Integer.class)).isZero();
    }
    static final String BASE="/api/v1/courses";

    MockHttpSession login(String email) {
        db.update("INSERT INTO users(email,password_hash,status,verified_at) VALUES(?,'unused','ACTIVE',NOW())",email);
        var session=new MockHttpSession();
        session.setAttribute(AuthSecurity.KEY,new Accounts.Identity(
            db.queryForObject("SELECT id FROM users WHERE email=?",Long.class,email),0));
        return session;
    }

    MockHttpSession s;
    String csrf,url,version;
    @org.junit.jupiter.api.BeforeEach void setup() throws Exception {
        importer.run(Files.readString(Path.of("../content/n5.json")),true);
        s=login("practice@example.invalid");
        Long course=db.queryForObject("SELECT id FROM grammar_courses WHERE code='n5-tai'",Long.class);
        url=BASE+"/"+course;
        version=db.queryForObject("SELECT id FROM course_versions WHERE live_course_id=?",String.class,course);
        csrf=new com.fasterxml.jackson.databind.ObjectMapper().readTree(mvc.perform(
            get("/api/v1/auth/csrf").session(s)).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    org.springframework.test.web.servlet.ResultActions send(String path,String key,String body) throws Exception {
        return mvc.perform(post(path).session(s).header("X-CSRF-Token",csrf).header("Idempotency-Key",key)
            .contentType("application/json").content(body));
    }
    org.springframework.test.web.servlet.ResultActions start(String key) throws Exception {
        return send(url+"/practice-sessions",key,"{\"versionId\":\""+version+"\"}");
    }
    String begin() throws Exception {
        var response=start("first").andExpect(status().isCreated())
            .andExpect(jsonPath("$.speaking.length()").value(2))
            .andExpect(jsonPath("$.attempts.length()").value(6))
            .andExpect(jsonPath("$.attempts[0].question.options.length()").value(3))
            .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("answers","rubric","explanation","feedback");
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(response).at("/session/id").asText();
    }
    String practice;
    java.util.List<Long> ids;
    void prepare() throws Exception {
        String session=begin();
        practice="/api/v1/practice-sessions/"+session;
        ids=db.queryForList("SELECT exercise_id FROM exercise_attempts WHERE session_id=? ORDER BY position_no",Long.class,session);
    }
    org.springframework.test.web.servlet.ResultActions answer(int i,String text,String key) throws Exception {
        return send(practice+"/answers",key,"{\"questionId\":\""+ids.get(i)+"\",\"answer\":\""+text+"\"}");
    }
    @Autowired com.linguamate.course.ReviewWorker worker;
    @Test void starterCompletion() throws Exception {
        importer.run(Files.readString(Path.of("../content/starter.json")),true);
        var course=db.queryForObject("SELECT id FROM grammar_courses WHERE code='starter-01'",Long.class);
        url=BASE+"/"+course;
        version=db.queryForObject("SELECT id FROM course_versions WHERE live_course_id=?",String.class,course);
        var response=start("starter").andExpect(status().isCreated())
            .andExpect(jsonPath("$.speaking.length()").value(2))
            .andExpect(jsonPath("$.attempts.length()").value(10))
            .andReturn().getResponse().getContentAsString();
        String id=new com.fasterxml.jackson.databind.ObjectMapper().readTree(response).at("/session/id").asText();
        practice="/api/v1/practice-sessions/"+id;
        ids=db.queryForList("SELECT exercise_id FROM exercise_attempts WHERE session_id=? ORDER BY position_no",Long.class,id);
        String[] values={"B","C","は","ありません","医者じゃありません","学生ですか",
                "私は医者です。","田中さんは先生です","いいえ会社員です","リンです"};
        for(int i=0;i<values.length;i++) {
            if(i==1)checkResume(id);
            answer(i,values[i],"starter-"+i)
            .andExpect(status().is2xxSuccessful()).andExpect(jsonPath("$.feedback.correct").value(true));
        }
        mvc.perform(get(practice).session(s)).andExpect(jsonPath("$.session.status").value("COMPLETED"))
            .andExpect(jsonPath("$.session.gradedCount").value(10));
        start("again").andExpect(status().isCreated()).andExpect(jsonPath("$.session.gradedCount").value(0));
        mvc.perform(get(practice).session(s)).andExpect(jsonPath("$.session.gradedCount").value(10));
    }

    void checkResume(String id) throws Exception {
        start("resume").andExpect(status().isOk()).andExpect(jsonPath("$.session.id").value(id))
            .andExpect(jsonPath("$.session.gradedCount").value(1));
        mvc.perform(get(practice+"/progress").session(s)).andExpect(jsonPath("$.position").value(2))
            .andExpect(jsonPath("$.step").value("WRITTEN"));
    }

    @Test void legacyDetails() throws Exception {
        var courses=db.queryForList("SELECT id FROM grammar_courses WHERE code IN ('n5-tai','n5-kudasai','n5-temoii')",Long.class);
        assertThat(courses).hasSize(3);
        for(Long course:courses)mvc.perform(get(BASE+"/"+course).session(s)).andExpect(status().isOk())
            .andExpect(jsonPath("$.course.id").value(course.toString()));
    }
    @Test void completion() throws Exception {
        prepare();
        String id=practice.substring(practice.lastIndexOf('/')+1);
        String body="{\"sessionId\":\""+id+"\"}";
        send(url+"/complete","early",body).andExpect(jsonPath("$.code").value("INVALID_STATE"));
        String[] values={"A","C","行きたい","たい","ラーメンが食べたいです。","コーヒーを飲みたいです。"};
        for(int i=0;i<values.length;i++) {
            if(i==1)checkResume(id);
            answer(i,values[i],"question-"+i).andExpect(status().is2xxSuccessful());
        }
        worker.poll();
        mvc.perform(get(practice).session(s)).andExpect(jsonPath("$.session.status").value("COMPLETED"))
            .andExpect(jsonPath("$.session.gradedCount").value(6));
        var mapper=new com.fasterxml.jackson.databind.ObjectMapper();
        String completed=mapper.readTree(send(url+"/complete","ok",body).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).required("completedAt").asText();
        mvc.perform(get("/api/v1/me/reviews").session(s))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].errors").value(1))
            .andExpect(jsonPath("$.items[0].sessionId").value(id));
        mvc.perform(get("/api/v1/me/reviews").session(login("reviews@example.invalid")))
            .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/v1/scenarios").session(s)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/scenarios").param("versionId",version).session(s))
            .andExpect(jsonPath("$.items[0].code").value("RESTAURANT"));
        start("again").andExpect(status().isCreated()).andExpect(jsonPath("$.session.gradedCount").value(0))
            .andExpect(jsonPath("$.courseStatus").value("COMPLETED"));
        send(url+"/complete","again",body).andExpect(jsonPath("$.completedAt").value(completed));
        start("first").andExpect(jsonPath("$.session.id").value(id));
        mvc.perform(get("/api/v1/me/progress").session(s)).andExpect(status().isOk())
            .andExpect(jsonPath("$.completedCount").value(1)).andExpect(jsonPath("$.startedCount").value(1))
            .andExpect(jsonPath("$.resumeSessionId").isString()).andExpect(jsonPath("$.lastStudiedAt").isString());
        mvc.perform(get("/api/v1/me/activities").session(s).param("size","1").param("page","2"))
            .andExpect(jsonPath("$.total").value(3)).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get("/api/v1/me/activities").session(s).param("type","COURSE").param("status","COMPLETED"))
            .andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/v1/me/practice-sessions").session(s).param("status","COMPLETED"))
            .andExpect(jsonPath("$.items[0].gradedCount").value(6)).andExpect(jsonPath("$.items[0].id").value(id));
        var other=login("history@example.invalid");
        mvc.perform(get("/api/v1/me/progress").session(other)).andExpect(jsonPath("$.startedCount").value(0))
            .andExpect(jsonPath("$.lastStudiedAt").doesNotExist());
        mvc.perform(get("/api/v1/me/activities").session(other)).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/v1/me/activities").session(s).param("type","INVALID")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/me/practice-sessions").session(other)).andExpect(jsonPath("$.total").value(0));
    }

    @Test void mistakeFilters() throws Exception {
        prepare();
        answer(0,"A","wrong").andExpect(status().isOk());
        answer(1,"C","right").andExpect(status().isOk());
        String errors="/api/v1/me/errors";
        var course=url.substring(url.lastIndexOf('/')+1);
        mvc.perform(get(errors).session(s).param("source","PRACTICE").param("kind","GRAMMAR").param("courseId",course))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].questionId").value(ids.get(0).toString()))
            .andExpect(jsonPath("$.items[0].sessionId").isString())
            .andExpect(jsonPath("$.items[0].messageId").doesNotExist())
            .andExpect(jsonPath("$.items[0].original").value(org.hamcrest.Matchers.startsWith("A · ")));
        mvc.perform(get(errors).session(s).param("kind","UNNATURAL")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(errors).session(s).param("source","CONVERSATION")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(errors).session(s).param("source","OTHER")).andExpect(status().isBadRequest());
        mvc.perform(get(errors).session(login("no-errors@example.invalid"))).andExpect(jsonPath("$.total").value(0));
    }
    @Test void conversationHistory() throws Exception {
        db.update("""
            INSERT INTO conversations(user_id,scenario_id,scenario_snapshot,version_id,jlpt_level,request_id,status)
            SELECT u.id,c.id,JSON_OBJECT('title','Dinner'),?,'N5','example','ACTIVE'
            FROM users u JOIN conversation_scenarios c ON c.code='RESTAURANT' WHERE u.email='practice@example.invalid'
            """,version);
        Long id=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        db.update("""
            INSERT INTO conversation_messages(conversation_id,user_id,seq_no,speaker,body,request_id,status)
            SELECT id,user_id,1,'USER','original','message','SENT' FROM conversations WHERE id=?
            """,id);
        db.update("""
            INSERT INTO error_records(user_id,message_id,error_no,kind,original_text,corrected_text,explanation,occurred_at)
            SELECT user_id,id,1,'UNNATURAL',body,'better','context',NOW(3)
            FROM conversation_messages WHERE conversation_id=?
            """,id);
        mvc.perform(get("/api/v1/me/errors").session(s).param("kind","UNNATURAL").param("source","CONVERSATION"))
            .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].conversationId").value(id.toString()))
            .andExpect(jsonPath("$.items[0].courseId").isString()).andExpect(jsonPath("$.items[0].messageId").isString())
            .andExpect(jsonPath("$.items[0].sessionId").doesNotExist());
        mvc.perform(get("/api/v1/me/conversations").session(s).param("status","ACTIVE"))
            .andExpect(jsonPath("$.items[0].title").value("Dinner"));
        mvc.perform(get("/api/v1/conversations/"+id).session(s)).andExpect(jsonPath("$.messages").isArray());
        mvc.perform(get("/api/v1/conversations/"+id).session(login("outsider@example.invalid"))).andExpect(status().isNotFound());
    }
    @Test void redo() throws Exception {
        prepare();
        answer(0,"A","first").andExpect(status().isOk());
        String body="{\"questionId\":\""+ids.get(0)+"\",\"answer\":\"B\",\"replaces\":\"first\"}";
        for(int i=0;i<2;i++) send(practice+"/answers","second",body)
            .andExpect(status().isOk()).andExpect(jsonPath("$.feedback.correct").value(true));
        answer(4,"ラーメンを飲みたいです","failed").andExpect(jsonPath("$.feedback.correct").value(false));
        db.update("UPDATE exercise_attempts SET status='FAILED' WHERE exercise_id=?",ids.get(4));
        send(practice+"/answers","fixed","{\"questionId\":\""+ids.get(4)+"\",\"answer\":\"new\",\"replaces\":\"failed\"}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("new"));
    }
    @Test void sentenceRedoWithoutAI() throws Exception {
        prepare();
        answer(4,"ラーメンを飲みたいです","drink").andExpect(status().isOk())
            .andExpect(jsonPath("$.feedback.correct").value(false));
        send(practice+"/answers","eat","{\"questionId\":\""+ids.get(4)+"\",\"answer\":\"ラーメンを食べたいです\",\"replaces\":\"drink\"}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.feedback.correct").value(true))
            .andExpect(jsonPath("$.feedback.mode").value("LOCAL"));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ai_usage_logs WHERE user_id=(SELECT id FROM users WHERE email='practice@example.invalid')",Integer.class)).isZero();
    }
    @Test void grade() throws Exception {
        prepare();
        answer(0,"D","bad").andExpect(status().isBadRequest());
        for(int n=0;n<2;n++) answer(0,"A","one").andExpect(status().isOk())
            .andExpect(jsonPath("$.feedback.correct").value(false));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM error_records WHERE version_id=?",Integer.class,version)).isEqualTo(1);
        answer(0,"B","one").andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        answer(0,"B","different").andExpect(jsonPath("$.code").value("ALREADY_SUBMITTED"));
        answer(2,"x".repeat(101),"long").andExpect(status().isBadRequest());
        answer(2,"行きたい","blank").andExpect(jsonPath("$.feedback.correct").value(true));
        answer(4,"ラーメンを食べたいです","open").andExpect(status().isOk())
            .andExpect(jsonPath("$.feedback.mode").value("LOCAL"))
            .andExpect(jsonPath("$.feedback.correct").value(true));
    }
    @Test void resume() throws Exception {
        String id=begin();
        for(String key:new String[]{"first","another"})
            start(key).andExpect(status().isOk()).andExpect(jsonPath("$.session.id").value(id));
        String path="/api/v1/practice-sessions/"+id;
        mvc.perform(get(path).session(login("other@example.invalid"))).andExpect(status().isNotFound());
        mvc.perform(get(url).session(s)).andExpect(jsonPath("$.activeSessionId").value(id));
        version="999999";
        start("first").andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        start("new").andExpect(jsonPath("$.code").value("VERSION_CHANGED"));
    }
}
