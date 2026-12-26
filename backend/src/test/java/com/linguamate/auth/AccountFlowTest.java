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
    final String address=UUID.randomUUID()+"@example.org";
    final Map<String,String> credentials=Map.of("email",address,"password",PASS);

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
