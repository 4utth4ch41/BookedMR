package com.bookedmr.backend.auth.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.util.ReflectionTestUtils;

import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.auth.entity.RefreshToken;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.repository.RefreshTokenRepository;
import com.bookedmr.backend.auth.security.AccessTokens;
import com.bookedmr.backend.auth.security.SecureTokenGenerator;
import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.enums.UserStatus;
import com.bookedmr.backend.user.repository.UserRepository;

import jakarta.persistence.EntityManager;

class SessionServiceTests {
    private final Instant now = Instant.parse("2026-12-23T00:00:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final AuthSessionRepository sessions = mock(AuthSessionRepository.class);
    private final String key = key();
    private final AccessTokens tokens = new AccessTokens(key, clock, sessions);
    private final UUID sid = UUID.randomUUID();

    private static String key() {
        byte[] bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private AuthSession session(Instant start) {
        var session = new AuthSession(1L, start);
        ReflectionTestUtils.setField(session, "id", sid);
        return session;
    }

    @Test
    void signedJwtExpiresAtEarlierOfSessionOrFifteenMinutes() {
        var token = tokens.issue(session(now));
        assertEquals(now.plusSeconds(900), tokens.decode(token.getTokenValue()).getExpiresAt());
        assertEquals(now.plusSeconds(60), tokens.issue(session(now.minusSeconds(28740))).getExpiresAt());
        var later = new AccessTokens(key, Clock.offset(clock, java.time.Duration.ofMinutes(15)), sessions);
        assertThrows(JwtException.class, () -> later.decode(token.getTokenValue()));
        var other = new AccessTokens(key(), clock, sessions);
        assertThrows(JwtException.class, () -> other.decode(token.getTokenValue()));
    }

    @Test
    void missingOrShortKeyCannotIssueTokens() {
        assertThrows(AuthFailure.class, () -> new AccessTokens("", clock, sessions).requireConfigured());
        assertThrows(IllegalStateException.class, () -> new AccessTokens("AA==", clock, sessions));
    }

    @Test
    void rotationPreservesHistoryAndReplayRevokesOnlyAffectedSession() {
        var generator = new SecureTokenGenerator();
        var user = new User("admin", "a@example.org", "First", "Last", null);
        user.setStatus(UserStatus.ACTIVE);
        var users = mock(UserRepository.class);
        var repo = mock(RefreshTokenRepository.class);
        var em = mock(EntityManager.class);
        var auth = new AuthSupport(mock(AuditLogRepository.class), clock, null, null, generator);
        var session = session(now.minusSeconds(60));
        var raw = generator.generate();
        var hash = generator.hash(raw);
        var original = new RefreshToken(sid, hash, session.getCreatedAt(), session.getExpiresAt());
        ReflectionTestUtils.setField(original, "id", UUID.randomUUID());
        when(repo.findSessionId(hash)).thenReturn(Optional.of(sid));
        when(sessions.findOwnerId(sid)).thenReturn(Optional.of(1L));
        when(users.findLockedById(1L)).thenReturn(Optional.of(user));
        when(sessions.findLockedById(sid)).thenReturn(Optional.of(session));
        when(repo.findLockedByTokenHash(hash)).thenReturn(Optional.of(original));
        when(repo.save(any())).thenAnswer(call -> {
            RefreshToken successor = call.getArgument(0);
            ReflectionTestUtils.setField(successor, "id", UUID.randomUUID());
            return successor;
        });
        var service = new SessionService(null, tokens, users, sessions, repo,
                new SessionRevocation(sessions, repo), auth, em);
        var grant = service.rotate(raw);
        assertTrue(original.isUsed());
        assertNotNull(original.getReplacedById());
        assertFalse(raw.equals(grant.refresh()));
        assertEquals(session.getExpiresAt(), grant.deadline());
        assertThrows(AuthFailure.class, () -> service.rotate(raw));
        assertTrue(session.isRevoked());
        verify(sessions, never()).findByUserIdAndRevokedAtIsNull(any());
        verify(repo, times(1)).save(any());
    }
}
