package com.bookedmr.backend.auth.service;

import static com.bookedmr.backend.audit.enums.AuditOutcome.SUCCESS;
import static com.bookedmr.backend.auth.enums.ActivationTokenPurpose.*;
import static com.bookedmr.backend.auth.service.AuthFailure.Code.*;
import static com.bookedmr.backend.user.enums.UserStatus.*;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.auth.bootstrap.EmailPolicy;
import com.bookedmr.backend.auth.entity.AccountActivationToken;
import com.bookedmr.backend.auth.entity.UserLoginSecurity;
import com.bookedmr.backend.auth.enums.ActivationTokenPurpose;
import com.bookedmr.backend.auth.repository.AccountActivationTokenRepository;
import com.bookedmr.backend.auth.repository.UserLoginSecurityRepository;
import com.bookedmr.backend.user.Username;
import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.repository.UserRepository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor = AuthFailure.class)
public class InvitationService {
    private final UserRepository users;
    private final UserLoginSecurityRepository security;
    private final AccountActivationTokenRepository invitations;
    private final EntityManager em;
    private final AuthSupport auth;
    private final MailDelivery delivery;
    private final AdminAccess admins;

    @Value("${bookedmr.security.email.allowed-domains:}")
    private String domains;

    public long invite(Long actor, UUID sid, String username, String email,
            String firstName, String lastName, UserRole role,
            String reason) {
        admins.lock(actor, sid, null, "INVITATION");
        EmailPolicy policy;
        try {
            policy = new EmailPolicy(domains);
        } catch (IllegalArgumentException invalid) {
            throw auth.deny(actor, "INVITATION", null, UNAVAILABLE);
        }
        String address;
        String normalized;
        try {
            normalized = Username.normalize(username);
            address = policy.validate(email);
        } catch (IllegalArgumentException invalid) {
            throw auth.deny(actor, "INVITATION", null, INVALID_INPUT);
        }
        if (role == null || !validName(firstName) || !validName(lastName)) {
            throw auth.deny(actor, "INVITATION", null, INVALID_INPUT);
        }
        String adminReason = role == UserRole.ADMIN
                ? auth.requireReason(actor, "ADMIN_INVITATION", null, reason)
                : null;

        delivery.requireConfigured();
        if (users.existsByUsername(normalized) || users.existsByEmailIgnoreCase(address)) {
            throw auth.deny(actor, "INVITATION", null, CONFLICT);
        }
        User user = new User(normalized, address, firstName.strip(), lastName.strip(), actor);
        user.setRole(role);
        users.save(user);
        security.save(new UserLoginSecurity(user.getId()));
        if (role == UserRole.ADMIN) {
            auth.auditManagement(actor, "ADMIN_INVITATION",
                    user.getId(), adminReason);
        }

        issue(actor, user, INITIAL_INVITATION, auth.now());
        return user.getId();
    }

    private static boolean validName(String value) {
        if (value == null) return false;
        String stripped = value.strip();
        return !stripped.isEmpty() && stripped.codePointCount(0, stripped.length()) <= 100;
    }

    public void resend(Long actor, UUID sid, Long id) {
        User user = admins.lock(actor, sid, id, "RESEND")
                .filter(u -> u.getStatus() == PENDING_ACTIVATION)
                .orElseThrow(() -> auth.deny(actor, "RESEND", id, CONFLICT));
        Instant now = auth.now();
        if (AuthSupport.limited(invitations.findLatestCreatedAtByUserId(id),
                invitations.countResendInvitationsByUserId(id, now.minus(Duration.ofDays(1)), now), now)) {
            throw auth.deny(actor, "RESEND", id, RATE_LIMITED);
        }
        delivery.requireConfigured();
        invitations.findOutstandingByUserId(id).ifPresent(t -> t.revoke(now));
        em.flush();
        issue(actor, user, RESEND_INVITATION, now);
    }

    private void issue(Long actor, User user, ActivationTokenPurpose purpose, Instant now) {
        String raw = auth.tokens.generate();
        invitations.save(new AccountActivationToken(user.getId(), auth.tokens.hash(raw), purpose, actor, now));
        auth.audit(actor, purpose.name(), user.getId(), SUCCESS);
        delivery.send(AuthMail.Purpose.ACTIVATION, user, raw);
    }

    public void activate(String token, String password) {
        String hash = auth.hash(token, "ACTIVATION");
        Long id = invitations.findOwnerId(hash)
                .orElseThrow(() -> auth.deny(null, "ACTIVATION", null, INVALID_TOKEN));
        User user = users.findLockedById(id).filter(u -> u.getStatus() == PENDING_ACTIVATION)
                .orElseThrow(() -> auth.deny(null, "ACTIVATION", id, INVALID_TOKEN));
        AccountActivationToken invitation = invitations.findLockedByTokenHash(hash)
                .orElseThrow(() -> auth.deny(null, "ACTIVATION", id, INVALID_TOKEN));
        if (!invitation.isUsable(auth.now())) throw auth.deny(null, "ACTIVATION", id, INVALID_TOKEN);
        String encoded = auth.encode(password, "ACTIVATION", id);
        Instant now = auth.now();
        if (!invitation.isUsable(now)) throw auth.deny(null, "ACTIVATION", id, INVALID_TOKEN);
        invitation.markAsUsed(now);
        user.setPasswordHash(encoded);
        user.setStatus(ACTIVE);
        user.setActivatedAt(now);
        user.setPasswordChangedAt(now);
        user.setStatusChangedAt(now);
        user.setStatusChangedBy(id);
        auth.audit(id, "ACTIVATION", id, SUCCESS);
    }
}
