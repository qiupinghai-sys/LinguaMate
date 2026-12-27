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
