package com.linguamate.auth;

import com.linguamate.common.ApiFailure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;



@Service
class Recovery {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    Recovery(JdbcTemplate db,PasswordEncoder encoder) {this.db=db;this.encoder=encoder;}

    @Transactional
    public String issue(String email) {
        var ids=db.queryForList("SELECT id FROM users WHERE email=? AND status='ACTIVE' AND verified_at IS NOT NULL FOR UPDATE",Long.class,email);
        if(ids.isEmpty()) return null;
        Long user=ids.getFirst();
        db.update("""
            UPDATE password_reset_tokens SET revoked_at=UTC_TIMESTAMP(3)
            WHERE user_id=? AND used_at IS NULL AND revoked_at IS NULL
            """,user);
        String token=SecretToken.generate();
        db.update("""
            INSERT INTO password_reset_tokens(user_id,token_hash,expires_at)
            VALUES(?,?,UTC_TIMESTAMP(3)+INTERVAL 30 MINUTE)
            """,user,SecretToken.digest(token));
        return token;
    }

    @Transactional
    public void reset(String raw, String password) {
        SignupApi.validatePassword(password);
        byte[] hash=SecretToken.digest(raw);
        var ids=db.queryForList("SELECT user_id FROM password_reset_tokens WHERE token_hash=?",Long.class,hash);
        if(ids.isEmpty()) throw new ApiFailure(ApiFailure.Code.TOKEN_INVALID);
        Long user=ids.getFirst();
        var active=db.queryForList("SELECT id FROM users WHERE id=? AND status='ACTIVE' FOR UPDATE",Long.class,user);
        if(active.isEmpty() || db.update("""
            UPDATE password_reset_tokens SET used_at=UTC_TIMESTAMP(3)
            WHERE token_hash=? AND used_at IS NULL AND revoked_at IS NULL AND expires_at>UTC_TIMESTAMP(3)
            """,hash)!=1) throw new ApiFailure(ApiFailure.Code.TOKEN_INVALID);
        db.update("UPDATE users SET password_hash=?,session_version=session_version+1 WHERE id=?",encoder.encode(password),user);
    }
}
