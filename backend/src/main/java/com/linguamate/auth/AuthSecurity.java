package com.linguamate.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.slf4j.MDC;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.csrf.*;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.*;

@Configuration
class AuthSecurity {
    static final String KEY = "linguamate.identity";

    @Bean PasswordEncoder passwords() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
    @Bean SecurityFilterChain security(HttpSecurity http, Accounts accounts, ObjectMapper json) throws Exception {
        var csrf = new HttpSessionCsrfTokenRepository();
        csrf.setHeaderName("X-CSRF-Token");
        return http.csrf(c -> c.csrfTokenRepository(csrf))
            .requestCache(c -> c.disable()).logout(c -> c.disable())
            .exceptionHandling(c -> c
                .authenticationEntryPoint((req,res,e) -> error(json,res,401,"SESSION_EXPIRED"))
                .accessDeniedHandler((req,res,e) -> error(json,res,403,"CSRF_INVALID")))
            .addFilterBefore(new OncePerRequestFilter() {
                @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp,
                        FilterChain chain) throws ServletException, IOException {
                    var session = req.getSession(false);
                    if (session != null && session.getAttribute(KEY) instanceof Accounts.Identity id) {
                        var profile = accounts.active(id);
                        if (profile.isEmpty()) session.invalidate();
                        else SecurityContextHolder.getContext().setAuthentication(
                            UsernamePasswordAuthenticationToken.authenticated(profile.get(), null, List.of()));
                    }
                    chain.doFilter(req,resp);
                }
            }, AnonymousAuthenticationFilter.class)
            .authorizeHttpRequests(c -> c.requestMatchers("/api/v1/health","/api/v1/auth/csrf",
                "/api/v1/auth/register","/api/v1/auth/login","/api/v1/auth/verify","/api/v1/auth/resend",
                "/api/v1/auth/forgot-password","/api/v1/auth/reset-password").permitAll()
                .anyRequest().authenticated()).build();
    }

    private void error(ObjectMapper json, HttpServletResponse res, int status, String code) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        json.writeValue(res.getOutputStream(), Map.of("code",code,"requestId",MDC.get("requestId"),
                "message",status==401?"请重新登录":"页面已过期，请重试"));
    }
}
