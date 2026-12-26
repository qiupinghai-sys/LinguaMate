package com.linguamate.common;

import java.time.Instant;

public final class ApiFailure extends RuntimeException {
    public enum Code {
        VALIDATION_ERROR(400), TOKEN_INVALID(400), INVALID_CREDENTIALS(401), SESSION_EXPIRED(401),
        EMAIL_UNVERIFIED(403), ACCOUNT_DISABLED(403), CSRF_INVALID(403), RESOURCE_NOT_FOUND(404),
        EMAIL_IN_USE(409), VERSION_CHANGED(409), INVALID_STATE(409), ALREADY_SUBMITTED(409),
        IDEMPOTENCY_CONFLICT(409), RATE_LIMITED(429), QUOTA_EXCEEDED(429),
        INTERNAL_ERROR(500), SERVICE_UNAVAILABLE(503);
        final int status;
        Code(int status) { this.status = status; }
    }
    final Code code;
    final Instant retryAt;
    public ApiFailure(Code code) { this(code, null); }
    public ApiFailure(Code code, Instant retryAt) {
        this.code = code;
        this.retryAt = retryAt;
    }
}
