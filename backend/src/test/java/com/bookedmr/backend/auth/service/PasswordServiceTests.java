package com.bookedmr.backend.auth.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.auth.entity.PasswordResetToken;
import com.bookedmr.backend.auth.entity.UserLoginSecurity;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.repository.PasswordResetTokenRepository;
import com.bookedmr.backend.auth.repository.UserLoginSecurityRepository;
import com.bookedmr.backend.auth.security.PasswordValidator;
import com.bookedmr.backend.auth.security.SecureTokenGenerator;
import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;

import com.bookedmr.backend.user.repository.UserRepository;

import jakarta.persistence.EntityManager;

class PasswordServiceTests {
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordResetTokenRepository resets = mock(PasswordResetTokenRepository.class);
    private final UserLoginSecurityRepository logins = mock(UserLoginSecurityRepository.class);
    private final AuthSessionRepository sessions = mock(AuthSessionRepository.class);
    private final SessionRevocation revoke = mock(SessionRevocation.class);
    private final MailDelivery mail = mock(MailDelivery.class);
    private final Instant now = Instant.parse("2026-12-23T12:00:00Z");
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final SecureTokenGenerator tokens = new SecureTokenGenerator();
    private final AuthSupport auth = new AuthSupport(mock(AuditLogRepository.class), Clock.fixed(now, ZoneOffset.UTC),
            new PasswordValidator(Optional.of(p -> false)), encoder, tokens);
    private final PasswordService service = new PasswordService(users, resets, logins, sessions, revoke, mail, auth,
            mock(EntityManager.class), new AdminAccess(users, sessions, auth));
    private final User user = new User("test", "test@example.org", "First", "Last", null);
    private final UserLoginSecurity login = new UserLoginSecurity(2L);
    private final String raw = tokens.generate();
    private final String password = UUID.randomUUID().toString();
    private final PasswordResetToken reset = new PasswordResetToken(2L, tokens.hash(raw), now.minusSeconds(90));

    @BeforeEach
    void prepare() {
        ReflectionTestUtils.setField(user, "id", 2L);
        user.setStatus(UserStatus.ACTIVE);
        when(users.findLockedById(2L)).thenReturn(Optional.of(user));
        when(users.findLockedByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(logins.findLockedByUserId(2L)).thenReturn(Optional.of(login));
        when(resets.findOwnerId(tokens.hash(raw))).thenReturn(Optional.of(2L));
        when(resets.findLockedByTokenHash(tokens.hash(raw))).thenReturn(Optional.of(reset));
        when(resets.findOutstandingByUserId(2L)).thenReturn(Optional.of(reset));
        for (int i=0; i<5; i++) login.recordFailedAttempt(now);
    }

    @Test
    void lockedUserCanResetExactlyOnceWithoutUnlocking() {
        service.reset(raw, password);
        assertTrue(login.isLocked());
        assertTrue(reset.isUsed());
        verify(revoke).all(2L, "PASSWORD_RESET", now);
        assertThrows(AuthFailure.class, () -> service.reset(raw, password));
    }

    @Test
    void unknownInactiveAndThrottledRequestsPreserveState() {
        service.forgot("absent@example.org");
        user.setStatus(UserStatus.SUSPENDED);
        service.forgot(user.getEmail());
        user.setStatus(UserStatus.ACTIVE);
        when(resets.findLatestCreatedAtByUserId(2L)).thenReturn(Optional.of(now.minusSeconds(59)));
        service.forgot(user.getEmail());
        when(resets.findLatestCreatedAtByUserId(2L)).thenReturn(Optional.of(now.minusSeconds(60)));
        when(resets.countRequestsByUserId(2L, now.minusSeconds(86400), now)).thenReturn(5L);
        service.forgot(user.getEmail());
        verify(resets, never()).save(any());
        assertFalse(reset.isRevoked());
    }

    @Test
    void acceptedRequestRevokesPrevious() {
        service.forgot(user.getEmail());
        assertTrue(reset.isRevoked());
        verify(resets).save(any());
        verify(mail).send(eq(AuthMail.Purpose.PASSWORD_RESET), same(user), anyString());
    }

    @Test
    void changeRequiresCurrentPasswordAndRevokesAll() {
        UUID sid = UUID.randomUUID();
        when(sessions.findLockedById(sid)).thenReturn(Optional.of(new AuthSession(2L, now)));
        assertThrows(AuthFailure.class, () -> service.change(2L, sid, password, password));
        verifyNoInteractions(revoke);
        when(encoder.matches(any(), any())).thenReturn(true);
        service.change(2L, sid, password, UUID.randomUUID().toString());
        verify(revoke).all(2L, "PASSWORD_CHANGE", now);
        assertTrue(reset.isRevoked());
    }

    @Test
    void onlyAdminUnlocksAndClearsFailures() {
        UUID sid = UUID.randomUUID();
        assertThrows(AuthFailure.class, () -> service.unlock(2L, sid, 2L, "Identity verified"));
        when(sessions.liveRole(sid, 1L, now, now)).thenReturn(Optional.of(UserRole.ADMIN));
        User admin = new User("admin", "a@example.org", "First", "Last", null);
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        when(users.findLockedById(1L)).thenReturn(Optional.of(admin));
        service.unlock(1L, sid, 2L, "Identity verified");
        assertFalse(login.isLocked());
        assertEquals(0, login.getFailedAttempts());
        assertEquals(1L, login.getLastUnlockedBy());
    }
}
