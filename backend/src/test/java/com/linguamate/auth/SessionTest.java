package com.linguamate.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linguamate.TestDatabaseGuard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ActiveProfiles("test")
@ContextConfiguration(initializers=TestDatabaseGuard.class)
@SpringBootTest
@AutoConfigureMockMvc
class SessionTest {
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder;
    static final String BASE="/api/v1/auth/";
    static final String PASS="test-password-2026";
    String csrf(MockHttpSession s) throws Exception {
        var res=http.perform(get(BASE+"csrf").session(s)).andExpect(status().isOk()).andReturn();
        return json.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }
    ResultActions send(MockHttpSession s,String path,Object body) throws Exception {
        return http.perform(post(BASE+path).session(s).header("X-CSRF-Token",csrf(s))
            .contentType("application/json").content(json.writeValueAsBytes(body)));
    }
    @Test @Transactional void sessionLifecycle() throws Exception {
        var s=new MockHttpSession();
        var body=Map.of("email","student@example.org","password",PASS);
        db.update("insert into users(email,password_hash,status) values(?,?,'PENDING')",body.get("email"),encoder.encode(PASS));
        http.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
        http.perform(post(BASE+"login")).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        send(s,"login",body).andExpect(jsonPath("$.code").value("EMAIL_UNVERIFIED"));
        db.update("update users set status='ACTIVE', verified_at=now() where email=?",body.get("email"));
        var old=csrf(s);
        var login=send(s,"login",body).andExpect(status().isOk()).andReturn();
        var active=(MockHttpSession)login.getRequest().getSession(false);
        assertTrue(s.isInvalid());
        http.perform(get("/api/v1/me").session(active)).andExpect(jsonPath("$.email").value(body.get("email")));
        http.perform(post(BASE+"logout").session(active).header("X-CSRF-Token",old)).andExpect(status().isForbidden());
        send(active,"logout",Map.of()).andExpect(status().isOk());
        assertTrue(active.isInvalid());
    }
}
