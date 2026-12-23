package com.bookedmr.backend.auth.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.enums.AuditOutcome;
import com.bookedmr.backend.auth.entity.UserLoginSecurity;
import com.bookedmr.backend.auth.repository.UserLoginSecurityRepository;
import com.bookedmr.backend.user.Username;
import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.enums.UserStatus;
import com.bookedmr.backend.user.repository.UserRepository;

@Component
class LoginCredentials {
    private final UserRepository users;
    private final UserLoginSecurityRepository security;
    private final AuthSupport auth;
    private final SessionRevocation revocation;
    private final String dummyHash;

    LoginCredentials(UserRepository users, UserLoginSecurityRepository security, AuthSupport auth, SessionRevocation revocation) {
        this.users = users;
        this.security = security;
        this.auth = auth;
        this.revocation = revocation;
        this.dummyHash = auth.encoder.encode(UUID.randomUUID().toString());
    }

    // The caller owns the transaction, including session creation or the failed attempt.
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = AuthFailure.class)
    public User verify(String username, String password) {
        User user = lookup(username);
        Long id = user == null ? null : user.getId();
        UserLoginSecurity state = id == null ? null : security.findLockedByUserId(id).orElse(null);
        boolean eligible = state != null && user.getStatus() == UserStatus.ACTIVE && !state.isLocked();
        boolean matches = auth.encoder.matches(password == null ? "" : password,
                eligible ? user.getPasswordHash() : dummyHash) && password != null;
        if (!eligible || !matches) {
            if (eligible) {
                Instant now = auth.now();
                state.recordFailedAttempt(now);
                if (state.isLocked()) {
                    revocation.all(id, "LOGIN_LOCKED", now);
                    auth.audit(null, "LOGIN_LOCKED", id, AuditOutcome.SUCCESS);
                }
            }
            auth.audit(null, "LOGIN", id, AuditOutcome.FAILURE);
            throw new AuthFailure(AuthFailure.Code.INVALID_CREDENTIALS);
        }
        state.recordSuccessfulLogin();
        auth.audit(id, "LOGIN", id, AuditOutcome.SUCCESS);
        return user;
    }

    private User lookup(String username) {
        String normalized;
        try {
            normalized = Username.normalize(username);
        } catch (IllegalArgumentException invalid) {
            return null; // Use the same dummy verification and generic denial as unknown users.
        }
        return users.findLockedByUsername(normalized).orElse(null);
    }
}
