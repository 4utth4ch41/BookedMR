package com.bookedmr.backend.auth.security;

import java.util.Optional;

import org.springframework.stereotype.Component;

@Component
public class PasswordValidator {

    private static final int MIN_CODE_POINTS = 15;

    private final Optional<UnsafePasswordChecker> checker;

    public PasswordValidator(Optional<UnsafePasswordChecker> checker) {
        this.checker = checker;
    }

    public void validate(String password) {
        if (password == null || password.codePointCount(0, password.length()) < MIN_CODE_POINTS) {
            throw new IllegalArgumentException("Password must contain at least 15 characters");
        }

        // The production checker is pending. Never silently bypass this check.
        UnsafePasswordChecker requiredChecker = checker.orElseThrow(
                () -> new IllegalStateException("Unsafe password checker is unavailable"));
        if (requiredChecker.isUnsafe(password)) {
            throw new IllegalArgumentException("Unsafe password");
        }
    }
}
