package com.bookedmr.backend.auth.service;

import static com.bookedmr.backend.audit.enums.AuditOutcome.SUCCESS;
import static com.bookedmr.backend.auth.service.AuthFailure.Code.UNAUTHORIZED;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.auth.entity.RefreshToken;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.repository.RefreshTokenRepository;
import com.bookedmr.backend.auth.security.AccessTokens;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;
import com.bookedmr.backend.user.repository.UserRepository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor = AuthFailure.class)
public class SessionService {
    private final LoginCredentials credentials;
    private final AccessTokens access;
    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final RefreshTokenRepository refresh;
    private final SessionRevocation revocation;
    private final AuthSupport auth;
    private final EntityManager em;

    public record Grant(Jwt access, String refresh, Instant deadline, UserRole role) {
        @Override public String toString() { return "Grant[redacted]"; }
    }

    public Grant login(String username, String password) {
        access.requireConfigured();
        var user = credentials.verify(username, password);
        Instant now = auth.now();
        return issue(sessions.save(new AuthSession(user.getId(), now)), null, now, user.getRole());
    }

    public Grant rotate(String raw) {
        access.requireConfigured();
        String hash;
        try {
            hash = auth.tokens.hash(raw);
        } catch (IllegalArgumentException invalid) {
            throw denied(null);
        }
        UUID sid = refresh.findSessionId(hash).orElseThrow(() -> denied(null));
        Long id = sessions.findOwnerId(sid).orElseThrow(() -> denied(null));
        var owner = users.findLockedById(id).filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> denied(id));
        var session = sessions.findLockedById(sid).filter(s -> s.getUserId().equals(id))
                .orElseThrow(() -> denied(id));
        var token = refresh.findLockedByTokenHash(hash).filter(t -> t.getSessionId().equals(sid))
                .orElseThrow(() -> denied(id));
        Instant now = auth.now();
        if (token.isUsed()) {
            revocation.revoke(session, "REFRESH_REUSE", now);
            throw auth.deny(null, "REFRESH_REUSE", id, UNAUTHORIZED);
        }
        if (!session.isActive(now) || !token.isUsable(now)
                || !session.getExpiresAt().truncatedTo(ChronoUnit.SECONDS).isAfter(now)) throw denied(id);
        session.recordActivity(now);
        token.markAsUsed(now);
        // Release the partial unique index before inserting the successor.
        em.flush();
        Grant grant = issue(session, token, now, owner.getRole());
        auth.audit(id, "REFRESH", id, SUCCESS);
        return grant;
    }

    private AuthFailure denied(Long id) {
        return auth.deny(null, "REFRESH", id, UNAUTHORIZED);
    }

    private Grant issue(AuthSession session, RefreshToken previous, Instant now, UserRole role) {
        String raw = auth.tokens.generate();
        var next = refresh.save(new RefreshToken(session.getId(), auth.tokens.hash(raw), now, session.getExpiresAt()));
        if (previous != null) previous.linkReplacement(next);
        return new Grant(access.issue(session), raw, session.getExpiresAt(), role);
    }

    public void logout(Long id, UUID sid) {
        users.findLockedById(id).orElseThrow(() -> new AuthFailure(UNAUTHORIZED));
        var session = sessions.findLockedById(sid).filter(s -> s.getUserId().equals(id))
                .orElseThrow(() -> new AuthFailure(UNAUTHORIZED));
        revocation.revoke(session, "LOGOUT", auth.now());
        auth.audit(id, "LOGOUT", id, SUCCESS);
    }
}
