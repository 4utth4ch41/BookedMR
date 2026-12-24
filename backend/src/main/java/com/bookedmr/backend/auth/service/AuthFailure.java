package com.bookedmr.backend.auth.service;

import org.springframework.http.HttpStatus;
import com.bookedmr.backend.common.ApiStatus;

// Only expected denials may commit counters and audit records.
public final class AuthFailure extends RuntimeException {
    public enum Code {
        INVALID_INPUT(ApiStatus.INVALID_INPUT),
        INVALID_TOKEN(ApiStatus.INVALID_TOKEN),
        PASSWORD_REJECTED(ApiStatus.PASSWORD_REJECTED),
        INVALID_CREDENTIALS(ApiStatus.INVALID_CREDENTIALS),
        UNAUTHORIZED(ApiStatus.UNAUTHORIZED),
        FORBIDDEN(ApiStatus.FORBIDDEN),
        CONFLICT(ApiStatus.CONFLICT),
        RATE_LIMITED(ApiStatus.RATE_LIMITED),
        UNAVAILABLE(ApiStatus.UNAVAILABLE);

        public final ApiStatus apiStatus;
        public final HttpStatus status;

        Code(ApiStatus apiStatus) {
            this.apiStatus = apiStatus;
            this.status = apiStatus.getStatus();
        }
    }

    public final Code code;

    public AuthFailure(Code code) {
        super(code.name());
        this.code = code;
    }
}
