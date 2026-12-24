package com.bookedmr.backend.auth.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class AdminAccess {
    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final AuthSupport auth;

    // A request may have waited behind logout, account lock or a role change.
    // Serialize both accounts in ID order, then recheck the actor's live authority.
    public Optional<User> lock(Long actor, UUID sid, Long target, String event) {
        Optional<User> other = Optional.empty();
        if (target != null && target < actor) other = users.findLockedById(target);
        var admin = users.findLockedById(actor);
        if (target != null && target > actor) other = users.findLockedById(target);
        var now = auth.now();
        if (admin.isEmpty() || sessions.liveRole(sid, actor, now, now).orElse(null) != UserRole.ADMIN) {
            throw auth.deny(actor, event, target, AuthFailure.Code.FORBIDDEN);
        }
        return actor.equals(target) ? admin : other;
    }
}
