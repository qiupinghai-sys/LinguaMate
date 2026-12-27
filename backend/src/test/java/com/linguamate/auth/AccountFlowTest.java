package com.linguamate.auth;

import com.linguamate.common.ApiFailure;
import com.linguamate.email.AccountMail;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AccountFlowTest extends SessionTest {
    @MockitoBean AccountMail mail;
    @Autowired Signup signup;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean RegistrationPolicy policy;

    @Test void localAccessRequiresExplicitDevLoopback() {
        var env=new org.springframework.mock.env.MockEnvironment().withProperty("server.address","127.0.0.1");
        env.setActiveProfiles("dev");
        assertFalse(new RegistrationPolicy(env).allowPending());
        env.setProperty("DEV_SKIP_EMAIL_VERIFICATION","true");
        assertTrue(new RegistrationPolicy(env).allowPending());
        env.setActiveProfiles("dev","prod");
        assertFalse(new RegistrationPolicy(env).allowPending());
        env.setActiveProfiles("dev");
        env.setProperty("server.address","0.0.0.0");
        assertFalse(new RegistrationPolicy(env).allowPending());
    }

    @Test void localRegistrationNeverVerifiesOrSends() throws Exception {
        doReturn(true).when(policy).allowPending();
        var browser=new MockHttpSession();
        send(browser,"register",credentials).andExpect(status().isCreated())
            .andExpect(jsonPath("$.verificationRequired").value(false));
        send(browser,"resend",Map.of("email",address)).andExpect(status().isOk());
        verify(mail,never()).trySend(anyString(),anyString(),anyBoolean());
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM email_verification_tokens WHERE target_email=?",Integer.class,address));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM users WHERE email=? AND status='PENDING' AND verified_at IS NULL",Integer.class,address));
        var active=(MockHttpSession)send(browser,"login",credentials).andExpect(status().isOk())
            .andReturn().getRequest().getSession(false);
        var me=org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/me");
        http.perform(me.session(active)).andExpect(status().isOk());
        doReturn(false).when(policy).allowPending();
        http.perform(me.session(active)).andExpect(status().isUnauthorized());
        send(new MockHttpSession(),"login",credentials).andExpect(jsonPath("$.code").value("EMAIL_UNVERIFIED"));
    }
    final String address=UUID.randomUUID()+"@example.org";
    final Map<String,String> credentials=Map.of("email",address,"password",PASS);

    @BeforeEach void mailReceipt() {
        when(mail.local()).thenReturn(true);
        when(mail.trySend(anyString(),anyString(),anyBoolean())).thenReturn(true);
        when(mail.verificationNotice(anyBoolean())).thenCallRealMethod();
    }

    @AfterEach void cleanup() {
        for (String table:List.of("email_verification_tokens","password_reset_tokens")) {
            db.update("DELETE FROM "+table+" WHERE user_id IN (SELECT id FROM users WHERE email=?)",address);
        }
        db.update("DELETE FROM users WHERE email=?",address);
    }

    String captured(boolean reset) {
        var raw=ArgumentCaptor.forClass(String.class);
        verify(mail,atLeastOnce()).trySend(eq(address),raw.capture(),eq(reset));
        return raw.getValue();
    }

    @Test void newPasswordPolicy() throws Exception {
        var browser=new MockHttpSession();
        for(String invalid:List.of("1234a","abcdef","123456","汉字测试12","ABCDEF１","a1"+"x".repeat(63))) {
            send(browser,"register",Map.of("email",address,"password",invalid))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            send(browser,"reset-password",Map.of("token","unused","password",invalid))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        SignupApi.validatePassword("A1"+"x".repeat(62));
        send(browser,"register",Map.of("email",address,"password","abc123")).andExpect(status().isCreated());
    }

    @Test void passwordRecovery() throws Exception {
        var client=new MockHttpSession();
        send(client,"register",credentials).andExpect(status().isCreated());
        send(client,"verify",Map.of("token",captured(false))).andExpect(status().isOk());
        var oldSession=(MockHttpSession)send(client,"login",credentials).andExpect(status().isOk())
            .andReturn().getRequest().getSession(false);
        var other=new MockHttpSession();
        var unknown=send(other,"forgot-password",Map.of("email","unknown@example.org"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        send(other,"forgot-password",Map.of("email",address))
            .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(unknown));
        verify(mail,timeout(5000)).trySend(eq(address),anyString(),eq(true));
        String first=captured(true);
        send(other,"forgot-password",Map.of("email",address)).andExpect(status().isOk());
        verify(mail,timeout(5000).times(2)).trySend(eq(address),anyString(),eq(true));
        String next="A12345";
        send(other,"reset-password",Map.of("token",first,"password",next)).andExpect(status().isBadRequest());
        var reset=Map.of("token",captured(true),"password",next);
        send(other,"reset-password",reset).andExpect(status().isOk());
        send(other,"reset-password",reset).andExpect(status().isBadRequest());
        http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/me")
            .session(oldSession)).andExpect(status().isUnauthorized());
        send(other,"login",credentials).andExpect(status().isUnauthorized());
        send(other,"login",Map.of("email",address,"password",next)).andExpect(status().isOk());
    }

    @Test void expiredLinksAreRejected() throws Exception {
        var client=new MockHttpSession();
        send(client,"register",credentials).andExpect(status().isCreated());
        String link=captured(false);
        db.update("UPDATE email_verification_tokens SET created_at=now()-INTERVAL 2 DAY,expires_at=now()-INTERVAL 1 DAY WHERE token_hash=?",SecretToken.digest(link));
        send(client,"verify",Map.of("token",link)).andExpect(status().isBadRequest());
        signup.verify(signup.issue(address));
        send(client,"forgot-password",Map.of("email",address)).andExpect(status().isOk());
        verify(mail,timeout(5000)).trySend(eq(address),anyString(),eq(true));
        String reset=captured(true);
        db.update("UPDATE password_reset_tokens SET created_at=now()-INTERVAL 2 DAY,expires_at=now()-INTERVAL 1 DAY WHERE token_hash=?",SecretToken.digest(reset));
        send(client,"reset-password",Map.of("token",reset,"password",PASS)).andExpect(status().isBadRequest());
    }

    @Test void registerAndRace() throws Exception {
        var browser=new MockHttpSession();
        send(browser,"register",credentials).andExpect(status().isCreated());
        send(browser,"register",credentials).andExpect(status().isConflict());
        String first=captured(false);
        send(browser,"resend",Map.of("email",address)).andExpect(status().isOk());
        String current=captured(false);
        assertNotEquals(first,current);
        send(browser,"verify",Map.of("token",first)).andExpect(status().isBadRequest());
        var start=new CountDownLatch(1);
        Callable<Boolean> consume=()->{
            start.await();
            try { signup.verify(current); return true; }
            catch(ApiFailure invalid) { return false; }
        };
        try(var pool=Executors.newFixedThreadPool(2)) {
            var one=pool.submit(consume);
            var two=pool.submit(consume);
            start.countDown();
            assertNotEquals(one.get(10,TimeUnit.SECONDS),two.get(10,TimeUnit.SECONDS));
        }
        send(new MockHttpSession(),"verify",Map.of("token",current))
            .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
        send(browser,"login",credentials).andExpect(status().isOk());
    }
}
