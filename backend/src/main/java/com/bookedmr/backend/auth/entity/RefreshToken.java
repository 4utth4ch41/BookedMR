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
@Table(name = "refresh_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {

    public static final Duration MAX_TOKEN_TTL =
            Duration.ofHours(8);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "session_id", nullable = false, updatable = false)
    private UUID sessionId;

    @Column(
        name = "token_hash",
        nullable = false,
        unique = true,
        length = 64,
        updatable = false
    )
    private String tokenHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "replaced_by_id")
    private UUID replacedById;

    public RefreshToken(
            UUID sessionId,
            String tokenHash,
            Instant now,
            Instant sessionExpiresAt
    ) {
        this.sessionId = Objects.requireNonNull(sessionId);

        if (tokenHash == null
                || !tokenHash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException(
                    "Invalid token hash"
            );
        }

        this.tokenHash = tokenHash;

        this.createdAt = Objects.requireNonNull(now)
                .truncatedTo(ChronoUnit.MICROS);

        Instant sessionExpiry =
                Objects.requireNonNull(sessionExpiresAt)
                        .truncatedTo(ChronoUnit.MICROS);

        Instant maximumExpiry =
                createdAt.plus(MAX_TOKEN_TTL);

        this.expiresAt = sessionExpiry.isBefore(maximumExpiry)
                ? sessionExpiry
                : maximumExpiry;

        if (!expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException(
                    "Invalid token expiration"
            );
        }
    }

    public boolean isExpired(Instant now) {
        return !Objects.requireNonNull(now)
                .isBefore(expiresAt);
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isUsable(Instant now) {
        Objects.requireNonNull(now);

        return !now.isBefore(createdAt)
                && !isExpired(now)
                && !isUsed()
                && !isRevoked();
    }

    public void markAsUsed(Instant now) {
        if (!isUsable(now)) {
            throw new IllegalStateException(
                    "Refresh token is not usable"
            );
        }

        usedAt = now;
    }

    public void linkReplacement(RefreshToken replacement) {
        Objects.requireNonNull(replacement);

        if (!isUsed()) {
            throw new IllegalStateException(
                    "Token must be used before replacement"
            );
        }

        if (isRevoked()) {
            throw new IllegalStateException(
                    "Revoked token cannot be replaced"
            );
        }

        UUID replacementId =
                Objects.requireNonNull(replacement.getId());

        if (id == null || id.equals(replacementId)) {
            throw new IllegalArgumentException(
                    "Invalid replacement token"
            );
        }

        if (!sessionId.equals(replacement.getSessionId())) {
            throw new IllegalArgumentException(
                    "Replacement belongs to another session"
            );
        }

        if (replacedById != null
                && !replacedById.equals(replacementId)) {
            throw new IllegalStateException(
                    "Replacement already assigned"
            );
        }

        replacedById = replacementId;
    }

    public void revoke(Instant now) {
        Objects.requireNonNull(now);

        if (now.isBefore(createdAt)) {
            throw new IllegalArgumentException(
                    "Invalid revocation time"
            );
        }

        if (!isRevoked()) {
            revokedAt = now;
        }
    }
}