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
import com.bookedmr.backend.auth.entity.AccountActivationToken;
import com.bookedmr.backend.auth.entity.UserLoginSecurity;
import com.bookedmr.backend.auth.enums.ActivationTokenPurpose;
import com.bookedmr.backend.auth.repository.AccountActivationTokenRepository;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.repository.UserLoginSecurityRepository;
import com.bookedmr.backend.auth.security.PasswordValidator;
import com.bookedmr.backend.auth.security.SecureTokenGenerator;
import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;
import com.bookedmr.backend.user.repository.UserRepository;

import jakarta.persistence.EntityManager;

class InvitationLoginTests {
    private final Instant now = Instant.parse("2026-12-23T01:00:00Z");
    private final UserRepository users = mock(UserRepository.class);
    private final UserLoginSecurityRepository security = mock(UserLoginSecurityRepository.class);
    private final AccountActivationTokenRepository invitations = mock(AccountActivationTokenRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final MailDelivery delivery = mock(MailDelivery.class);
    private final SecureTokenGenerator tokens = new SecureTokenGenerator();
    private final AuthSupport auth = new AuthSupport(mock(AuditLogRepository.class),
            Clock.fixed(now, ZoneOffset.UTC), new PasswordValidator(Optional.of(p -> false)), encoder, tokens);
    private final AuthSessionRepository sessions = mock(AuthSessionRepository.class);
    private final UUID sid = UUID.randomUUID();
    private final InvitationService service = new InvitationService(users, security, invitations,
            mock(EntityManager.class), auth, delivery, new AdminAccess(users, sessions, auth));
    private final User target = new User("user", "user@example.org", "First", "Last", 1L);
    private final SessionRevocation revocation = mock(SessionRevocation.class);
    private final UserLoginSecurity state = new UserLoginSecurity(2L);
    private final String candidate = UUID.randomUUID().toString();
    private final String raw = tokens.generate();
    private final AccountActivationToken token = new AccountActivationToken(2L, tokens.hash(raw),
            ActivationTokenPurpose.INITIAL_INVITATION, 1L, now.minusSeconds(61));

    @BeforeEach
    void setup() {
        User actor = new User("admin", "admin@example.org", "First", "Last", null);
        ReflectionTestUtils.setField(actor, "id", 1L);
        ReflectionTestUtils.setField(target, "id", 2L);
        ReflectionTestUtils.setField(service, "domains", "example.org");
        actor.setRole(UserRole.ADMIN);
        actor.setStatus(UserStatus.ACTIVE);
        when(sessions.liveRole(sid, 1L, now, now)).thenReturn(Optional.of(UserRole.ADMIN));
        when(users.findLockedById(1L)).thenReturn(Optional.of(actor));
        when(users.findLockedById(2L)).thenReturn(Optional.of(target));
        when(users.findLockedByUsername(target.getUsername())).thenReturn(Optional.of(target));
        when(security.findLockedByUserId(2L)).thenReturn(Optional.of(state));
        when(invitations.findOwnerId(tokens.hash(raw))).thenReturn(Optional.of(2L));
        when(invitations.findLockedByTokenHash(tokens.hash(raw))).thenReturn(Optional.of(token));
        when(invitations.findOutstandingByUserId(2L)).thenReturn(Optional.of(token));
    }

    @Test
    void rejectedResendsPreserveToken() {
        when(invitations.findLatestCreatedAtByUserId(2L)).thenReturn(Optional.of(now.minusSeconds(59)));
        assertEquals(AuthFailure.Code.RATE_LIMITED, assertThrows(AuthFailure.class, () -> service.resend(1L, sid, 2L)).code);
        when(invitations.findLatestCreatedAtByUserId(2L)).thenReturn(Optional.of(now.minusSeconds(60)));
        when(invitations.countResendInvitationsByUserId(2L, now.minusSeconds(86400), now)).thenReturn(5L);
        assertThrows(AuthFailure.class, () -> service.resend(1L, sid, 2L));
        assertFalse(token.isRevoked());
        verifyNoInteractions(delivery);
    }

    @Test
    void resendAtBoundaryReplacesOutstandingToken() {
        when(invitations.findLatestCreatedAtByUserId(2L)).thenReturn(Optional.of(now.minusSeconds(60)));
        service.resend(1L, sid, 2L);
        assertTrue(token.isRevoked());
        verify(invitations).save(argThat(t -> t.getPurpose() == ActivationTokenPurpose.RESEND_INVITATION));
        verify(delivery).send(eq(AuthMail.Purpose.ACTIVATION), same(target), anyString());
    }

    @Test
    void onlyActiveAdminCanInviteOrResend() {
        target.setStatus(UserStatus.ACTIVE);
        assertThrows(AuthFailure.class, () -> service.resend(2L, sid, 1L));
        assertThrows(AuthFailure.class, () -> service.invite(2L, sid, target.getUsername(), target.getEmail(), "F", "L", UserRole.ADMIN, "Assigned administrator duties"));
        verifyNoInteractions(delivery);
    }

    @Test
    void invalidPasswordDoesNotConsumeInvitation() {
        assertThrows(AuthFailure.class, () -> service.activate(raw, "x"));
        assertFalse(token.isUsed());
        service.activate(raw, candidate);
        assertTrue(token.isUsed());
        assertEquals(UserStatus.ACTIVE, target.getStatus());
        assertEquals(now, target.getActivatedAt());
        assertThrows(AuthFailure.class, () -> service.activate(raw, candidate));
    }

    @Test
    void rejectedTokenCannotActivate() {
        token.revoke(now);
        assertThrows(AuthFailure.class, () -> service.activate(raw, candidate));
        assertEquals(UserStatus.PENDING_ACTIVATION, target.getStatus());
    }

    @Test
    void loginLocksOnFifthAndNeverAutoUnlocks() {
        target.setStatus(UserStatus.ACTIVE);
        var login = new LoginCredentials(users, security, auth, revocation);
        for (int i=1; i<=6; i++) {
            String username = i % 2 == 0 ? "User" : "USER";
            assertThrows(AuthFailure.class, () -> login.verify(username, candidate));
            assertEquals(Math.min(5, i), state.getFailedAttempts());
            assertEquals(i >= 5, state.isLocked());
        }
        verify(revocation).all(2L, "LOGIN_LOCKED", now);
    }

    @Test
    void successClearsConsecutiveFailures() {
        target.setStatus(UserStatus.ACTIVE);
        var login = new LoginCredentials(users, security, auth, revocation);
        state.recordFailedAttempt(now);
        when(encoder.matches(any(), any())).thenReturn(true);
        assertSame(target, login.verify("UsEr", candidate));
        assertEquals(0, state.getFailedAttempts());
    }

    @Test
    void rejectsMalformedIdentifiersWithoutEmailLookupOrLocking() {
        var login = new LoginCredentials(users, security, auth, revocation);
        for (String invalid : new String[]{null, "", "ab", "a".repeat(31), "first last", " user", "user ",
                "user\n", "a\tb", "user@example.org", "ชื่อ", "a/b", "a+b", "abK"}) {
            assertEquals(AuthFailure.Code.INVALID_CREDENTIALS,
                    assertThrows(AuthFailure.class, () -> login.verify(invalid, candidate)).code);
            assertEquals(AuthFailure.Code.INVALID_INPUT, assertThrows(AuthFailure.class,
                    () -> service.invite(1L, sid, invalid, target.getEmail(), "F", "L", UserRole.EMPLOYEE, null)).code);
        }
        verify(users, never()).findLockedByEmail(any());
        verify(users, never()).findLockedByUsername(any());
        verify(users, never()).save(any());
        verifyNoInteractions(delivery);
        assertEquals(0, state.getFailedAttempts());
    }

    @Test
    void usernameBoundariesAndDuplicateCheckUseCanonicalForm() {
        assertEquals("a_1", new User("A_1", "a@example.org", "A", "B", null).getUsername());
        String input = "I.-" + "Z".repeat(27);
        String expected = "i.-" + "z".repeat(27);
        assertEquals(expected, new User(input, "b@example.org", "A", "B", null).getUsername());
        when(users.existsByUsername(expected)).thenReturn(true);
        assertEquals(AuthFailure.Code.CONFLICT, assertThrows(AuthFailure.class,
                () -> service.invite(1L, sid, input, target.getEmail(), "F", "L", UserRole.EMPLOYEE, null)).code);
        verify(users, never()).save(any());
        verify(delivery, never()).send(any(), any(), any());
    }
}
