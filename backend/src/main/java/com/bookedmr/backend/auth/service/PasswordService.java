package com.bookedmr.backend.auth.service;

import static com.bookedmr.backend.audit.enums.AuditOutcome.*;
import static com.bookedmr.backend.auth.service.AuthFailure.Code.*;
import static com.bookedmr.backend.user.enums.UserStatus.ACTIVE;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.auth.entity.PasswordResetToken;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.repository.PasswordResetTokenRepository;
import com.bookedmr.backend.auth.repository.UserLoginSecurityRepository;
import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.repository.UserRepository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor = AuthFailure.class)
public class PasswordService {
    private final UserRepository users;
    private final PasswordResetTokenRepository resets;
    private final UserLoginSecurityRepository logins;
    private final AuthSessionRepository sessions;
    private final SessionRevocation revocation;
    private final MailDelivery delivery;
    private final AuthSupport auth;
    private final EntityManager em;
    private final AdminAccess admins;

    public void forgot(String email) {
        delivery.requireConfigured();
        User user = email == null ? null : users.findLockedByEmail(email.strip()).orElse(null);
        if (user == null || user.getStatus() != ACTIVE) {
            auth.audit(null, "RESET_REQUEST", user == null ? null : user.getId(), DENIED);
            return;
        }
        Long id = user.getId();
        Instant now = auth.now();
        if (AuthSupport.limited(resets.findLatestCreatedAtByUserId(id),
                resets.countRequestsByUserId(id, now.minus(Duration.ofDays(1)), now), now)) {
            auth.audit(null, "RESET_REQUEST", id, DENIED);
            return;
        }
        resets.findOutstandingByUserId(id).ifPresent(t -> t.revoke(now));
        em.flush();
        String raw = auth.tokens.generate();
        resets.save(new PasswordResetToken(id, auth.tokens.hash(raw), now));
        auth.audit(null, "RESET_REQUEST", id, SUCCESS);
        delivery.send(AuthMail.Purpose.PASSWORD_RESET, user, raw);
    }

    public void reset(String raw, String password) {
        String hash = auth.hash(raw, "PASSWORD_RESET");
        Long id = resets.findOwnerId(hash)
                .orElseThrow(() -> auth.deny(null, "PASSWORD_RESET", null, INVALID_TOKEN));
        User user = users.findLockedById(id).filter(u -> u.getStatus() == ACTIVE)
                .orElseThrow(() -> auth.deny(null, "PASSWORD_RESET", id, INVALID_TOKEN));
        var token = resets.findLockedByTokenHash(hash)
                .orElseThrow(() -> auth.deny(null, "PASSWORD_RESET", id, INVALID_TOKEN));
        if (!token.isUsable(auth.now())) throw auth.deny(null, "PASSWORD_RESET", id, INVALID_TOKEN);
        String encoded = auth.encode(password, "PASSWORD_RESET", id);
        Instant now = auth.now();
        if (!token.isUsable(now)) throw auth.deny(null, "PASSWORD_RESET", id, INVALID_TOKEN);
        token.markAsUsed(now);
        replace(user, encoded, "PASSWORD_RESET", now);
    }

    public void change(Long id, UUID sid, String current, String password) {
        User user = users.findLockedById(id).filter(u -> u.getStatus() == ACTIVE)
                .orElseThrow(() -> new AuthFailure(UNAUTHORIZED));
        sessions.findLockedById(sid).filter(s -> s.getUserId().equals(id) && s.isActive(auth.now()))
                .orElseThrow(() -> new AuthFailure(UNAUTHORIZED));
        if (!auth.encoder.matches(current, user.getPasswordHash())) {
            throw auth.deny(id, "PASSWORD_CHANGE", id, INVALID_CREDENTIALS);
        }
        String encoded = auth.encode(password, "PASSWORD_CHANGE", id);
        Instant now = auth.now();
        resets.findOutstandingByUserId(id).ifPresent(token -> token.revoke(now));
        replace(user, encoded, "PASSWORD_CHANGE", now);
    }

    private void replace(User user, String encoded, String event, Instant now) {
        user.setPasswordHash(encoded);
        user.setPasswordChangedAt(now);
        revocation.all(user.getId(), event, now);
        // Password recovery never changes the independent Admin-controlled login lock.
        auth.audit(user.getId(), event, user.getId(), SUCCESS);
    }

    public void unlock(Long actor, UUID sid, Long id,
            String reason) {
        admins.lock(actor, sid, id, "ADMIN_UNLOCK")
                .orElseThrow(() -> auth.deny(actor, "ADMIN_UNLOCK", id, CONFLICT));
        var state = logins.findLockedByUserId(id).filter(s -> s.isLocked())
                .orElseThrow(() -> auth.deny(actor, "ADMIN_UNLOCK", id, CONFLICT));
        String validatedReason = auth.requireReason(
                actor, "ADMIN_UNLOCK", id, reason);

        state.unlock(actor, auth.now());

        auth.auditManagement(
                actor, "ADMIN_UNLOCK", id, validatedReason);
        auth.audit(actor, "ADMIN_UNLOCK", id, SUCCESS);
    }
}
