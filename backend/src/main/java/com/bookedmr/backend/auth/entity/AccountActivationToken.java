package com.bookedmr.backend.auth.entity;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

import com.bookedmr.backend.auth.enums.ActivationTokenPurpose;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "account_activation_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccountActivationToken {

    public static final Duration TOKEN_TTL =
            Duration.ofHours(24);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(
        name = "token_hash",
        nullable = false,
        unique = true,
        length = 64,
        updatable = false
    )
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "purpose",
        nullable = false,
        length = 30,
        updatable = false
    )
    private ActivationTokenPurpose purpose;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public AccountActivationToken(
            Long userId,
            String tokenHash,
            ActivationTokenPurpose purpose,
            Long createdBy,
            Instant now
    ) {
        this.userId = Objects.requireNonNull(userId);
        this.purpose = Objects.requireNonNull(purpose);
        this.createdBy = createdBy;

        if (tokenHash == null ||
                !tokenHash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException(
                "Invalid token hash"
            );
        }

        this.tokenHash = tokenHash;

        this.createdAt = Objects.requireNonNull(now)
                .truncatedTo(ChronoUnit.MICROS);

        this.expiresAt = createdAt.plus(TOKEN_TTL);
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
                "Token is not usable"
            );
        }

        usedAt = now;
    }

    public void revoke(Instant now) {
        Objects.requireNonNull(now);

        if (isUsed()) {
            throw new IllegalStateException(
                "Used token cannot be revoked"
            );
        }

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