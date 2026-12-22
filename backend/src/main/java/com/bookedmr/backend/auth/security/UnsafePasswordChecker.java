package com.bookedmr.backend.auth.security;

@FunctionalInterface
public interface UnsafePasswordChecker {

    /** Check the exact candidate without logging or storing it. */
    boolean isUnsafe(String password);
}
