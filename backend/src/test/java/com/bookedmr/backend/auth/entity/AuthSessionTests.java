package com.bookedmr.backend.auth.entity;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class AuthSessionTests {

    private static final Instant NOW =
            Instant.parse("2026-12-22T03:00:00Z");

    private AuthSession newSession() {
        return new AuthSession(1L, NOW);
    }

    // TC-01
    @Test
    void shouldInitializeSession() {
        var session = newSession();

        assertNull(session.getId());
        assertEquals(1L, session.getUserId());
        assertEquals(NOW, session.getCreatedAt());
        assertEquals(NOW, session.getLastActivityAt());
        assertNull(session.getRevokedAt());
        assertNull(session.getRevocationReason());
        assertTrue(session.isActive(NOW));
    }

    // TC-02
    @Test
    void shouldHaveFixedEightHourLifetime() {
        var session = newSession();

        assertEquals(
                Duration.ofHours(8),
                Duration.between(
                        session.getCreatedAt(),
                        session.getExpiresAt()
                )
        );
    }

    // TC-03
    @Test
    void shouldBeActiveBeforeExpiration() {
        var session = newSession();

        assertTrue(session.isActive(
                session.getExpiresAt().minusSeconds(1)
        ));
    }

    // TC-04
    @Test
    void shouldExpireAtExactBoundary() {
        var session = newSession();

        assertTrue(session.isExpired(session.getExpiresAt()));
        assertFalse(session.isActive(session.getExpiresAt()));
    }

    // TC-05
    @Test
    void shouldBeInactiveAfterExpiration() {
        var session = newSession();
        var afterExpiry = session.getExpiresAt().plusSeconds(1);

        assertTrue(session.isExpired(afterExpiry));
        assertFalse(session.isActive(afterExpiry));
    }

    // TC-06
    @Test
    void shouldRecordActivity() {
        var session = newSession();
        var activityTime = NOW.plusSeconds(60);

        session.recordActivity(activityTime);

        assertEquals(
                activityTime,
                session.getLastActivityAt()
        );
    }

    // TC-07
    @Test
    void activityShouldNotExtendExpiration() {
        var session = newSession();
        var originalExpiry = session.getExpiresAt();

        session.recordActivity(
                originalExpiry.minusSeconds(1)
        );

        assertEquals(
                originalExpiry,
                session.getExpiresAt()
        );
    }

    // TC-08
    @Test
    void shouldRejectActivityAfterExpiration() {
        var session = newSession();

        assertThrows(
                IllegalStateException.class,
                () -> session.recordActivity(
                        session.getExpiresAt()
                )
        );

        assertEquals(NOW, session.getLastActivityAt());
    }

    // TC-09
    @Test
    void shouldRejectActivityAfterRevocation() {
        var session = newSession();

        session.revoke("LOGOUT", NOW);

        assertThrows(
                IllegalStateException.class,
                () -> session.recordActivity(
                        NOW.plusSeconds(1)
                )
        );
    }

    // TC-10
    @Test
    void shouldRejectBackwardActivityTime() {
        var session = newSession();

        session.recordActivity(NOW.plusSeconds(60));

        assertThrows(
                IllegalArgumentException.class,
                () -> session.recordActivity(
                        NOW.plusSeconds(30)
                )
        );

        assertEquals(
                NOW.plusSeconds(60),
                session.getLastActivityAt()
        );
    }

    // TC-11
    @Test
    void shouldRevokeSession() {
        var session = newSession();
        var revokedAt = NOW.plusSeconds(60);

        session.revoke("LOGOUT", revokedAt);

        assertTrue(session.isRevoked());
        assertFalse(session.isActive(revokedAt));
        assertEquals(revokedAt, session.getRevokedAt());
        assertEquals("LOGOUT", session.getRevocationReason());
    }

    // TC-12
    @Test
    void repeatedRevocationShouldPreserveOriginalValues() {
        var session = newSession();

        session.revoke("LOGOUT", NOW);

        session.revoke(
                "PASSWORD_CHANGED",
                NOW.plusSeconds(60)
        );

        assertEquals(NOW, session.getRevokedAt());
        assertEquals("LOGOUT", session.getRevocationReason());
    }

    // TC-13
    @Test
    void shouldRejectInvalidRevocationReason() {
        var session = newSession();

        for (String reason : new String[]{
                null, "", " ", "a".repeat(51)
        }) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> session.revoke(reason, NOW)
            );
        }

        assertFalse(session.isRevoked());
        assertNull(session.getRevocationReason());
    }

    // TC-14
    @Test
    void shouldRejectNullRequiredFields() {
        assertThrows(
                NullPointerException.class,
                () -> new AuthSession(null, NOW)
        );

        assertThrows(
                NullPointerException.class,
                () -> new AuthSession(1L, null)
        );
    }

    // TC-15
    @Test
    void shouldRejectEventBeforeCreationTime() {
        var session = newSession();
        var invalidTime = NOW.minusSeconds(1);

        assertFalse(session.isActive(invalidTime));

        assertThrows(
                IllegalStateException.class,
                () -> session.recordActivity(invalidTime)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> session.revoke("LOGOUT", invalidTime)
        );

        assertFalse(session.isRevoked());
    }
}