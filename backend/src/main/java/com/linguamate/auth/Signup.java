package com.linguamate.auth;

import com.linguamate.common.ApiFailure;
import static com.linguamate.common.ApiFailure.Code.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;

@Service
class Signup {
    private final JdbcTemplate db;
    private final RegistrationPolicy policy;
    Signup(JdbcTemplate db, RegistrationPolicy policy) {this.db=db; this.policy=policy;}
    boolean localAccess() { return policy.allowPending(); }

    @Transactional
    public String create(String email, String hash) {
        try {
            db.update("INSERT INTO users(email,password_hash,status) VALUES(?,?,'PENDING')",email,hash);
        } catch (DuplicateKeyException ex) {throw new ApiFailure(EMAIL_IN_USE);}
        return issue(email);
    }

    @Transactional
    public String issue(String email) {
        if (policy.allowPending()) return null;
        var users=db.queryForList("SELECT id FROM users WHERE email=? AND status='PENDING' FOR UPDATE",Long.class,email);
        if (users.isEmpty()) return null;
        Long user=users.getFirst();
        db.update("""
            UPDATE email_verification_tokens SET revoked_at=UTC_TIMESTAMP(3)
            WHERE user_id=? AND purpose='SIGNUP' AND used_at IS NULL AND revoked_at IS NULL
            """,user);
        String token=SecretToken.generate();
        db.update("""
            INSERT INTO email_verification_tokens(user_id,token_hash,purpose,target_email,expires_at)
            VALUES(?,?,'SIGNUP',?,UTC_TIMESTAMP(3)+INTERVAL 24 HOUR)
            """,user,SecretToken.digest(token),email);
        return token;
    }

    @Transactional
    public void verify(String raw) {
        byte[] hash=SecretToken.digest(raw);
        var ids=db.queryForList("SELECT user_id FROM email_verification_tokens WHERE token_hash=? AND purpose='SIGNUP'",Long.class,hash);
        if(ids.isEmpty()) throw new ApiFailure(TOKEN_INVALID);
        Long user=ids.getFirst();
        // Serialize resend and consumption in the same lock order.
        var emails=db.queryForList("SELECT email FROM users WHERE id=? AND status='PENDING' FOR UPDATE",String.class,user);
        if(emails.isEmpty() || db.update("""
            UPDATE email_verification_tokens SET used_at=UTC_TIMESTAMP(3)
            WHERE token_hash=? AND target_email=? AND used_at IS NULL AND revoked_at IS NULL
              AND expires_at>UTC_TIMESTAMP(3)
            """,hash,emails.getFirst())!=1) throw new ApiFailure(TOKEN_INVALID);
        db.update("UPDATE users SET status='ACTIVE',verified_at=UTC_TIMESTAMP(3) WHERE id=?",user);
    }
}

final class SecretToken {
    private static final SecureRandom RANDOM=new SecureRandom();
    static String generate() {
        byte[] bytes=new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    static byte[] digest(String raw) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
        } catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
