package com.bookedmr.backend.auth.dto;

import java.time.Instant;

import com.bookedmr.backend.user.enums.UserRole;

public final class AuthDtos {
    private AuthDtos() {}

    public record Invitation(String username, String email, String firstName, String lastName, UserRole role, String reason) {
        @Override public String toString() { return "Invitation[redacted]"; }
    }
    public record Unlock(String reason) {
        @Override public String toString() {
            return "Unlock[redacted]";
        }
    }

    public record UserId(long userId) {}
    public record Login(String username, String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    public record TokenPassword(String token, String password) {
        @Override public String toString() { return "TokenPassword[redacted]"; }
    }
    public record Forgot(String email) {
        @Override public String toString() { return "Forgot[redacted]"; }
    }
    public record Change(String currentPassword, String password) {
        @Override public String toString() { return "Change[redacted]"; }
    }
    public record Access(String accessToken, Instant expiresAt, Instant sessionExpiresAt, long userId, UserRole role) {
        @Override public String toString() { return "Access[redacted]"; }
    }
    public record Csrf(String token) {
        @Override public String toString() { return "Csrf[redacted]"; }
    }
}
