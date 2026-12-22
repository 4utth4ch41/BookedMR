package com.bookedmr.backend.auth.entity;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class RefreshTokenTests {

    private static final Instant NOW =
            Instant.parse("2026-12-22T03:00:00Z");

    private static final Instant SESSION_EXPIRY =
            NOW.plus(Duration.ofHours(8));

    private static final UUID SESSION_ID =
            UUID.fromString(
                    "00000000-0000-0000-0000-000000000001"
            );

    private static final String HASH = "a".repeat(64);

    private RefreshToken newToken() {
        return new RefreshToken(
                SESSION_ID,
                HASH,
                NOW,
                SESSION_EXPIRY
        );
    }

    private RefreshToken tokenWithId(UUID sessionId) {
        var token = new RefreshToken(
                sessionId,
                HASH,
                NOW,
                SESSION_EXPIRY
        );

        ReflectionTestUtils.setField(
                token,
                "id",
                UUID.randomUUID()
        );

        return token;
    }

    // TC-01
    @Test
    void shouldInitializeToken() {
        var token = newToken();

        assertNull(token.getId());
        assertEquals(SESSION_ID, token.getSessionId());
        assertEquals(HASH, token.getTokenHash());
        assertEquals(NOW, token.getCreatedAt());
        assertEquals(SESSION_EXPIRY, token.getExpiresAt());
        assertNull(token.getUsedAt());
        assertNull(token.getRevokedAt());
        assertNull(token.getReplacedById());
        assertTrue(token.isUsable(NOW));
    }

    // TC-02
    @Test
    void expirationShouldBeCappedBySession() {
        var expiry = NOW.plus(Duration.ofHours(2));

        var token = new RefreshToken(
                SESSION_ID, HASH, NOW, expiry
        );

        assertEquals(expiry, token.getExpiresAt());
    }

    // TC-03
    @Test
    void shouldNotExceedEightHourLifetime() {
        var token = new RefreshToken(
                SESSION_ID,
                HASH,
                NOW,
                NOW.plus(Duration.ofHours(12))
        );

        assertEquals(
                NOW.plus(Duration.ofHours(8)),
                token.getExpiresAt()
        );
    }

    // TC-04
    @Test
    void shouldRejectExpiredSessionAtCreation() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new RefreshToken(
                        SESSION_ID, HASH, NOW, NOW
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new RefreshToken(
                        SESSION_ID,
                        HASH,
                        NOW,
                        NOW.minusSeconds(1)
                )
        );
    }

    // TC-05
    @Test
    void shouldBeUsableBeforeExpiration() {
        var token = newToken();

        assertTrue(token.isUsable(
                token.getExpiresAt().minusSeconds(1)
        ));
    }

    // TC-06
    @Test
    void shouldExpireAtExactBoundary() {
        var token = newToken();

        assertTrue(token.isExpired(token.getExpiresAt()));
        assertFalse(token.isUsable(token.getExpiresAt()));
    }

    // TC-07
    @Test
    void shouldMarkTokenAsUsed() {
        var token = newToken();
        var usedAt = NOW.plusSeconds(60);

        token.markAsUsed(usedAt);

        assertTrue(token.isUsed());
        assertEquals(usedAt, token.getUsedAt());
        assertFalse(token.isUsable(usedAt));
    }

    // TC-08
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

    // TC-09
    @Test
    void shouldPreventExpiredTokenUsage() {
        var token = newToken();

        assertThrows(
                IllegalStateException.class,
                () -> token.markAsUsed(token.getExpiresAt())
        );

        assertNull(token.getUsedAt());
    }

    // TC-10
    @Test
    void shouldRevokeToken() {
        var token = newToken();
        var revokedAt = NOW.plusSeconds(60);

        token.revoke(revokedAt);

        assertTrue(token.isRevoked());
        assertEquals(revokedAt, token.getRevokedAt());
        assertFalse(token.isUsable(revokedAt));
    }

    // TC-11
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
    void shouldLinkReplacementToken() {
        var original = tokenWithId(SESSION_ID);
        var replacement = tokenWithId(SESSION_ID);

        original.markAsUsed(NOW);
        original.linkReplacement(replacement);

        assertEquals(
                replacement.getId(),
                original.getReplacedById()
        );

        assertTrue(original.isUsed());
        assertTrue(replacement.isUsable(NOW));
    }

    // TC-14
    @Test
    void shouldRejectReplacementBeforeUsage() {
        var original = tokenWithId(SESSION_ID);
        var replacement = tokenWithId(SESSION_ID);

        assertThrows(
                IllegalStateException.class,
                () -> original.linkReplacement(replacement)
        );

        assertNull(original.getReplacedById());
    }

    // TC-15
    @Test
    void shouldRejectSelfReplacement() {
        var token = tokenWithId(SESSION_ID);

        token.markAsUsed(NOW);

        assertThrows(
                IllegalArgumentException.class,
                () -> token.linkReplacement(token)
        );

        assertNull(token.getReplacedById());
    }

    // TC-16
    @Test
    void shouldRejectCrossSessionReplacement() {
        var original = tokenWithId(SESSION_ID);
        var replacement = tokenWithId(UUID.randomUUID());

        original.markAsUsed(NOW);

        assertThrows(
                IllegalArgumentException.class,
                () -> original.linkReplacement(replacement)
        );

        assertNull(original.getReplacedById());
    }

    // TC-17
    @Test
    void shouldRejectReplacementOverwrite() {
        var original = tokenWithId(SESSION_ID);
        var firstReplacement = tokenWithId(SESSION_ID);
        var secondReplacement = tokenWithId(SESSION_ID);

        original.markAsUsed(NOW);
        original.linkReplacement(firstReplacement);

        assertThrows(
                IllegalStateException.class,
                () -> original.linkReplacement(secondReplacement)
        );

        assertEquals(
                firstReplacement.getId(),
                original.getReplacedById()
        );
    }

    // TC-18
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
                    () -> new RefreshToken(
                            SESSION_ID,
                            invalidHash,
                            NOW,
                            SESSION_EXPIRY
                    )
            );
        }
    }

    // TC-19
    @Test
    void shouldRejectNullRequiredFields() {
        assertThrows(
                NullPointerException.class,
                () -> new RefreshToken(
                        null, HASH, NOW, SESSION_EXPIRY
                )
        );

        assertThrows(
                NullPointerException.class,
                () -> new RefreshToken(
                        SESSION_ID, HASH, null, SESSION_EXPIRY
                )
        );

        assertThrows(
                NullPointerException.class,
                () -> new RefreshToken(
                        SESSION_ID, HASH, NOW, null
                )
        );
    }

    // TC-20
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