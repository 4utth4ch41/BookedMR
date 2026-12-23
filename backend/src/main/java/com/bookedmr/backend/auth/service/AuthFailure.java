package com.bookedmr.backend.auth.service;

import org.springframework.http.HttpStatus;

// Only expected denials may commit counters and audit records.
public final class AuthFailure extends RuntimeException {
    public enum Code {
        INVALID_INPUT(HttpStatus.BAD_REQUEST),
        INVALID_TOKEN(HttpStatus.BAD_REQUEST),
        PASSWORD_REJECTED(HttpStatus.BAD_REQUEST),
        INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
        UNAUTHORIZED(HttpStatus.UNAUTHORIZED),
        FORBIDDEN(HttpStatus.FORBIDDEN),
        CONFLICT(HttpStatus.CONFLICT),
        RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
        UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE);

        public final HttpStatus status;

        Code(HttpStatus status) {
            this.status = status;
        }
    }

    public final Code code;

    public AuthFailure(Code code) {
        super(code.name());
        this.code = code;
    }
}
