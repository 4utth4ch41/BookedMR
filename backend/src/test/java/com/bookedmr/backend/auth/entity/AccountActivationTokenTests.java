package com.bookedmr.backend.auth.entity;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.bookedmr.backend.auth.enums.ActivationTokenPurpose;

class AccountActivationTokenTests {

    private static final Instant NOW =
            Instant.parse("2026-12-22T03:00:00Z");

    private static final String HASH = "a".repeat(64);

    private AccountActivationToken newToken() {
        return new AccountActivationToken(
                1L,
                HASH,
                ActivationTokenPurpose.INITIAL_INVITATION,
                2L,
                NOW
        );
    }

    // TC-01
    @Test
    void shouldInitializeTokenCorrectly() {
        var token = newToken();

        assertNull(token.getId());
        assertEquals(1L, token.getUserId());
        assertEquals(HASH, token.getTokenHash());
        assertEquals(
                ActivationTokenPurpose.INITIAL_INVITATION,
                token.getPurpose()
        );
        assertEquals(2L, token.getCreatedBy());
        assertEquals(NOW, token.getCreatedAt());
        assertNull(token.getUsedAt());
        assertNull(token.getRevokedAt());
        assertTrue(token.isUsable(NOW));
    }

    // TC-02
    @Test
    void shouldExpireAfter24Hours() {
        var token = newToken();

        assertEquals(
                Duration.ofHours(24),
                Duration.between(
                        token.getCreatedAt(),
                        token.getExpiresAt()
                )
        );
    }

    // TC-03
    @Test
    void shouldBeUsableBeforeExpiration() {
        var token = newToken();

        assertTrue(token.isUsable(
                token.getExpiresAt().minusNanos(1000)
        ));
    }

    // TC-04
    @Test
    void shouldExpireAtExactBoundary() {
        var token = newToken();

        assertTrue(token.isExpired(token.getExpiresAt()));
        assertFalse(token.isUsable(token.getExpiresAt()));
    }

    // TC-05
    @Test
    void shouldExpireAfterDeadline() {
        var token = newToken();

        assertTrue(token.isExpired(
                token.getExpiresAt().plusSeconds(1)
        ));
    }

    // TC-06
    @Test
    void shouldMarkTokenAsUsed() {
        var token = newToken();
        var usedAt = NOW.plusSeconds(60);

        token.markAsUsed(usedAt);

        assertTrue(token.isUsed());
        assertEquals(usedAt, token.getUsedAt());
        assertFalse(token.isUsable(usedAt));
        assertNull(token.getRevokedAt());
    }

    // TC-07
    @Test
    void shouldPreventTokenReuse() {
        var token = newToken();

        token.markAsUsed(NOW);

        assertThrows(
                IllegalStateException.class,
                () -> token.markAsUsed(NOW.plusSeconds(1))
        );

        assertEquals(NOW, token.getUsedAt());
    }

    // TC-08
    @Test
    void shouldRejectExpiredTokenUsage() {
        var token = newToken();

        assertThrows(
                IllegalStateException.class,
                () -> token.markAsUsed(token.getExpiresAt())
        );

        assertNull(token.getUsedAt());
    }

    // TC-09
    @Test
    void shouldRevokeToken() {
        var token = newToken();

        token.revoke(NOW);

        assertTrue(token.isRevoked());
        assertEquals(NOW, token.getRevokedAt());
        assertNull(token.getUsedAt());
        assertFalse(token.isUsable(NOW));
    }

    // TC-10
    @Test
    void shouldPreventRevokedTokenUsage() {
        var token = newToken();

        token.revoke(NOW);

        assertThrows(
                IllegalStateException.class,
                () -> token.markAsUsed(NOW)
        );

        assertNull(token.getUsedAt());
    }

    // TC-11
    @Test
    void shouldPreventRevocationOfUsedToken() {
        var token = newToken();

        token.markAsUsed(NOW);

        assertThrows(
                IllegalStateException.class,
                () -> token.revoke(NOW)
        );

        assertNull(token.getRevokedAt());
    }

    // TC-12
    @Test
    void repeatedRevocationShouldPreserveTimestamp() {
        var token = newToken();

        token.revoke(NOW);
        token.revoke(NOW.plusSeconds(60));

        assertEquals(NOW, token.getRevokedAt());
    }

    // TC-13
    @Test
    void shouldRejectInvalidTokenHash() {
        for (String invalidHash : new String[]{
                null,
                "",
                "invalid",
                "a".repeat(63),
                "a".repeat(65),
                "g".repeat(64),
                "A".repeat(64)
        }) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new AccountActivationToken(
                            1L,
                            invalidHash,
                            ActivationTokenPurpose.INITIAL_INVITATION,
                            2L,
                            NOW
                    )
            );
        }
    }

    // TC-14
    @Test
    void shouldAllowRevocationOfExpiredToken() {
        var token = newToken();
        var expiredAt = token.getExpiresAt();

        token.revoke(expiredAt);

        assertTrue(token.isExpired(expiredAt));
        assertTrue(token.isRevoked());
        assertEquals(expiredAt, token.getRevokedAt());
    }

    // TC-15
    @Test
    void shouldRejectNullRequiredFields() {
        assertThrows(
                NullPointerException.class,
                () -> new AccountActivationToken(
                        null,
                        HASH,
                        ActivationTokenPurpose.INITIAL_INVITATION,
                        2L,
                        NOW
                )
        );

        assertThrows(
                NullPointerException.class,
                () -> new AccountActivationToken(
                        1L, HASH, null, 2L, NOW
                )
        );

        assertThrows(
                NullPointerException.class,
                () -> new AccountActivationToken(
                        1L,
                        HASH,
                        ActivationTokenPurpose.INITIAL_INVITATION,
                        2L,
                        null
                )
        );
    }

    // TC-16
    @Test
    void shouldRejectEventBeforeCreationTime() {
        var token = newToken();
        var invalidTime = NOW.minusSeconds(1);

        assertFalse(token.isUsable(invalidTime));

        assertThrows(
                IllegalStateException.class,
                () -> token.markAsUsed(invalidTime)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> token.revoke(invalidTime)
        );

        assertNull(token.getUsedAt());
        assertNull(token.getRevokedAt());
    }
}