package com.bookedmr.backend.auth.entity;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "user_login_security")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserLoginSecurity {

    public static final int MAX_FAILED_ATTEMPTS = 5;

    @Id
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts = 0;

    @Column(name = "last_failed_at")
    private Instant lastFailedAt;

    @Column(name = "locked_at")
    private Instant lockedAt;

    @Column(name = "last_unlocked_at")
    private Instant lastUnlockedAt;

    @Column(name = "last_unlocked_by")
    private Long lastUnlockedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public UserLoginSecurity(Long userId) {
        this.userId = Objects.requireNonNull(userId);
    }

    public boolean isLocked() {
        return lockedAt != null;
    }

    public void recordFailedAttempt(Instant now) {
        Objects.requireNonNull(now);

        if (isLocked()) {
            return;
        }

        failedAttempts++;
        lastFailedAt = now;

        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            failedAttempts = MAX_FAILED_ATTEMPTS;
            lockedAt = now;
        }
    }

    public void recordSuccessfulLogin() {
        if (isLocked()) {
            throw new IllegalStateException(
                "Account is locked"
            );
        }

        failedAttempts = 0;
    }

    public void unlock(Long adminId, Instant now) {
        Objects.requireNonNull(adminId);
        Objects.requireNonNull(now);

        if (!isLocked()) {
            throw new IllegalStateException(
                "Account is not locked"
            );
        }

        failedAttempts = 0;
        lockedAt = null;

        lastUnlockedAt = now;
        lastUnlockedBy = adminId;
    }

    @PrePersist
    protected void onCreate() {
        updatedAt = Instant.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}