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
            .andExpect(jsonPath("$.attempts.length()").value(5))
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
    @Test void completion() throws Exception {
        prepare();
        String id=practice.substring(practice.lastIndexOf('/')+1);
        String body="{\"sessionId\":\""+id+"\"}";
        send(url+"/complete","early",body).andExpect(jsonPath("$.code").value("INVALID_STATE"));
        String[] values={"A","C","行きたい","たい","ラーメンが食べたいです。"};
        for(int i=0;i<5;i++) answer(i,values[i],"question-"+i).andExpect(status().is2xxSuccessful());
        worker.poll();
        mvc.perform(get(practice).session(s)).andExpect(jsonPath("$.session.status").value("COMPLETED"))
            .andExpect(jsonPath("$.session.gradedCount").value(5));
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
            .andExpect(jsonPath("$.items[0].gradedCount").value(5)).andExpect(jsonPath("$.items[0].id").value(id));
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
