package com.linguamate.auth;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

@Repository
public class Accounts {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Profile(Long id, String email, String displayName, String level, Instant createdAt) {}
    record Account(Profile profile, String status, long version, String hash) {}
    record Identity(long id, long version) implements java.io.Serializable {}

    private final JdbcTemplate db;
    private final RegistrationPolicy policy;
    Accounts(JdbcTemplate db, RegistrationPolicy policy) {
        this.db = db;
        this.policy = policy;
    }

    static String normalize(String email) { return email.strip().toLowerCase(Locale.ROOT); }

    Optional<Account> find(String email) {
        return db.query("SELECT * FROM users WHERE email=?", (r, i) ->
            new Account(new Profile(r.getLong("id"), r.getString("email"),
                r.getString("display_name"), r.getString("jlpt_level"), r.getTimestamp("created_at").toInstant()),
                r.getString("status"), r.getLong("session_version"), r.getString("password_hash")),
                normalize(email)).stream().findFirst();
    }

    Optional<Profile> active(Identity key) {
        return db.query("""
            SELECT id,email,display_name,jlpt_level,created_at FROM users
            WHERE id=? AND session_version=? AND
              ((status='ACTIVE' AND verified_at IS NOT NULL) OR (status='PENDING' AND ?))
            """, (r,i) -> new Profile(r.getLong("id"), r.getString("email"),
                r.getString("display_name"), r.getString("jlpt_level"), r.getTimestamp("created_at").toInstant()),
                key.id(), key.version(), policy.allowPending()).stream().findFirst();
    }
}
