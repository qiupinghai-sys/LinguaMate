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
class CourseApiTest {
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

    @Test void catalog() throws Exception {
        importer.run(Files.readString(Path.of("../content/n5.json")),true);
        var s=login("lesson@example.invalid");
        var other=login("other@example.invalid");
        Long id=db.queryForObject("SELECT id FROM grammar_courses WHERE code='n5-tai'",Long.class);
        String url=BASE+"/"+id;
        mvc.perform(get(BASE).session(s).param("level","N5").param("status","NOT_STARTED").param("category","愿望"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].id").value(id.toString()));
        mvc.perform(get(BASE).session(s).param("level","N1")).andExpect(status().isBadRequest());
        mvc.perform(get(url).session(s)).andExpect(jsonPath("$.examples.length()").value(3))
            .andExpect(jsonPath("$.course.status").value("NOT_STARTED")).andExpect(jsonPath("$.questions").doesNotExist());
        String csrf=new com.fasterxml.jackson.databind.ObjectMapper().readTree(mvc.perform(
            get("/api/v1/auth/csrf").session(s)).andReturn().getResponse().getContentAsString()).get("token").asText();
        mvc.perform(post(url+"/start").session(s).header("X-CSRF-Token",csrf))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mvc.perform(get(BASE).session(other).param("status","IN_PROGRESS")).andExpect(jsonPath("$.total").value(0));
        db.update("UPDATE learning_records SET status='COMPLETED',completed_at=NOW(3) WHERE course_id=?",id);
        String query="SELECT completed_at FROM learning_records WHERE course_id=?";
        var time=db.queryForObject(query,String.class,id);
        mvc.perform(post(url+"/start").session(s).header("X-CSRF-Token",csrf))
            .andExpect(jsonPath("$.status").value("COMPLETED"));
        assertThat(db.queryForObject(query,String.class,id)).isEqualTo(time);
        db.update("UPDATE course_versions SET status='DRAFT' WHERE course_id=?",id);
        mvc.perform(get(url).session(s)).andExpect(status().isNotFound());
        mvc.perform(get(BASE+"/categories").session(s)).andExpect(jsonPath("$.items.length()").value(2));
        mvc.perform(post(url+"/start").session(s).header("X-CSRF-Token",csrf)).andExpect(status().isNotFound());
    }
}
