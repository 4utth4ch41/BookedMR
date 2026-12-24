package com.bookedmr.backend.auth.service;

import java.time.Instant;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.repository.RefreshTokenRepository;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class SessionRevocation {
    private final AuthSessionRepository sessions;
    private final RefreshTokenRepository refresh;

    // All session mutations acquire the owner lock first.
    public void all(Long id, String reason, Instant now) {
        for (var session : sessions.findByUserIdAndRevokedAtIsNull(id)) {
            revoke(session, reason, now);
        }
    }

    public void revoke(AuthSession session, String reason, Instant now) {
        session.revoke(reason, now);
        refresh.findOutstandingBySessionId(session.getId()).ifPresent(t -> t.revoke(now));
    }
}
