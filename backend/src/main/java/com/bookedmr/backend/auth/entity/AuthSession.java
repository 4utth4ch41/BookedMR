package com.bookedmr.backend.auth.entity;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "auth_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuthSession {

    public static final Duration SESSION_TTL =
            Duration.ofHours(8);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "last_activity_at", nullable = false)
    private Instant lastActivityAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revocation_reason", length = 50)
    private String revocationReason;

    public AuthSession(Long userId, Instant now) {
        this.userId = Objects.requireNonNull(userId);

        this.createdAt = Objects.requireNonNull(now)
                .truncatedTo(ChronoUnit.MICROS);

        this.expiresAt = createdAt.plus(SESSION_TTL);
        this.lastActivityAt = createdAt;
    }

    public boolean isExpired(Instant now) {
        return !Objects.requireNonNull(now)
                .isBefore(expiresAt);
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isActive(Instant now) {
        Objects.requireNonNull(now);

        return !now.isBefore(createdAt)
                && !isExpired(now)
                && !isRevoked();
    }

    public void recordActivity(Instant now) {
        if (!isActive(now)) {
            throw new IllegalStateException(
                    "Session is not active"
            );
        }

        if (now.isBefore(lastActivityAt)) {
            throw new IllegalArgumentException(
                    "Invalid activity time"
            );
        }

        lastActivityAt = now;
    }

    public void revoke(String reason, Instant now) {
        Objects.requireNonNull(now);

        if (reason == null
                || reason.isBlank()
                || reason.length() > 50) {
            throw new IllegalArgumentException(
                    "Invalid revocation reason"
            );
        }

        if (now.isBefore(createdAt)) {
            throw new IllegalArgumentException(
                    "Invalid revocation time"
            );
        }

        if (!isRevoked()) {
            revokedAt = now;
            revocationReason = reason;
        }
    }
}