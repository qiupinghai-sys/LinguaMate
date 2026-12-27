package com.linguamate.auth;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

@Component
class RegistrationPolicy {
    private final boolean localAccess;

    RegistrationPolicy(Environment env) {
        localAccess = env.acceptsProfiles(Profiles.of("dev & !prod"))
            && "127.0.0.1".equals(env.getProperty("server.address"))
            && env.getProperty("DEV_SKIP_EMAIL_VERIFICATION", Boolean.class, false);
    }

    boolean allowPending() { return localAccess; }
}
