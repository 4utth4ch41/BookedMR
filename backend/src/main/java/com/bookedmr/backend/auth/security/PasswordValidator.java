package com.bookedmr.backend.auth.security;

import java.util.Optional;

import org.springframework.stereotype.Component;

@Component
public class PasswordValidator {

    private static final int MIN_CODE_POINTS = 15;
    private static final int MAX_CODE_POINTS = 128;

    private final Optional<UnsafePasswordChecker> checker;

    public PasswordValidator(Optional<UnsafePasswordChecker> checker) {
        this.checker = checker;
    }

    public void validate(String password) {
        int length = password == null ? 0 : password.codePointCount(0, password.length());
        if (length < MIN_CODE_POINTS || length > MAX_CODE_POINTS) {
            throw new IllegalArgumentException("Password must contain 15 to 128 Unicode code points");
        }

        UnsafePasswordChecker requiredChecker = checker.orElseThrow(
                () -> new IllegalStateException("Unsafe password checker is unavailable"));
        if (requiredChecker.isUnsafe(password)) {
            throw new IllegalArgumentException("Unsafe password");
        }
    }
}
