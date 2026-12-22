package com.bookedmr.backend.auth.entity;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class UserLoginSecurityTests {

    private static final Instant NOW =
        Instant.parse("2026-12-22T03:00:00Z");

    @Test
    void newAccountShouldNotBeLocked() {
        UserLoginSecurity security =
            new UserLoginSecurity(1L);

        assertEquals(1L, security.getUserId());
        assertEquals(0, security.getFailedAttempts());
        assertFalse(security.isLocked());
        assertNull(security.getLockedAt());
    }

    @Test
    void shouldRecordFailedAttempt() {
        UserLoginSecurity security =
            new UserLoginSecurity(1L);

        security.recordFailedAttempt(NOW);

        assertEquals(1, security.getFailedAttempts());
        assertEquals(NOW, security.getLastFailedAt());
        assertFalse(security.isLocked());
    }

    @Test
    void shouldNotLockBeforeFiveAttempts() {
        UserLoginSecurity security =
            new UserLoginSecurity(1L);

        for (int i = 0; i < 4; i++) {
            security.recordFailedAttempt(NOW);
        }

        assertEquals(4, security.getFailedAttempts());
        assertFalse(security.isLocked());
    }

    @Test
    void shouldLockAfterFiveFailedAttempts() {
        UserLoginSecurity security = lockedAccount();

        assertEquals(5, security.getFailedAttempts());
        assertTrue(security.isLocked());
        assertEquals(NOW, security.getLockedAt());
    }

    @Test
    void shouldNotIncreaseAttemptsWhenLocked() {
        UserLoginSecurity security = lockedAccount();

        security.recordFailedAttempt(NOW.plusSeconds(60));

        assertEquals(5, security.getFailedAttempts());
        assertEquals(NOW, security.getLockedAt());
        assertEquals(NOW, security.getLastFailedAt());
    }

    @Test
    void successfulLoginShouldResetAttempts() {
        UserLoginSecurity security =
            new UserLoginSecurity(1L);

        security.recordFailedAttempt(NOW);
        security.recordFailedAttempt(NOW);

        security.recordSuccessfulLogin();

        assertEquals(0, security.getFailedAttempts());
        assertFalse(security.isLocked());
    }

    @Test
    void successfulLoginShouldNotUnlockAccount() {
        UserLoginSecurity security = lockedAccount();

        assertThrows(
            IllegalStateException.class,
            security::recordSuccessfulLogin
        );

        assertTrue(security.isLocked());
        assertEquals(5, security.getFailedAttempts());
    }

    @Test
    void adminShouldBeAbleToUnlockAccount() {
        UserLoginSecurity security = lockedAccount();

        Instant unlockTime = NOW.plusSeconds(60);

        security.unlock(2L, unlockTime);

        assertFalse(security.isLocked());
        assertEquals(0, security.getFailedAttempts());
        assertNull(security.getLockedAt());
        assertEquals(2L, security.getLastUnlockedBy());
        assertEquals(
            unlockTime,
            security.getLastUnlockedAt()
        );
    }

    @Test
    void shouldRejectUnlockWhenNotLocked() {
        UserLoginSecurity security =
            new UserLoginSecurity(1L);

        assertThrows(
            IllegalStateException.class,
            () -> security.unlock(2L, NOW)
        );
    }

    @Test
    void shouldRejectNullAdminId() {
        UserLoginSecurity security = lockedAccount();

        assertThrows(
            NullPointerException.class,
            () -> security.unlock(null, NOW)
        );

        assertTrue(security.isLocked());
    }

    private UserLoginSecurity lockedAccount() {
        UserLoginSecurity security =
            new UserLoginSecurity(1L);

        for (int i = 0; i < 5; i++) {
            security.recordFailedAttempt(NOW);
        }

        return security;
    }
}