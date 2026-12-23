package com.bookedmr.backend.auth.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.user.enums.UserRole;

import jakarta.persistence.LockModeType;

public interface AuthSessionRepository extends Repository<AuthSession, UUID> {

    AuthSession save(AuthSession entity);

    Optional<AuthSession> findById(UUID id);

    @Query("select s.userId from AuthSession s where s.id = :id")
    Optional<Long> findOwnerId(@Param("id") UUID id);

    @Query("""
            select u.role from AuthSession s, User u, UserLoginSecurity l
            where s.id = :sessionId and s.userId = :userId and u.id = s.userId and l.userId = u.id
              and u.status = com.bookedmr.backend.user.enums.UserStatus.ACTIVE and l.lockedAt is null
              and s.revokedAt is null and s.createdAt <= :now and s.expiresAt > :now
              and s.expiresAt >= :expiry
            """)
    Optional<UserRole> liveRole(@Param("sessionId") UUID sessionId, @Param("userId") Long userId,
            @Param("now") Instant now, @Param("expiry") Instant expiry);

    @Transactional(propagation = Propagation.MANDATORY)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AuthSession> findLockedById(UUID id);

    List<AuthSession> findByUserIdAndRevokedAtIsNull(Long userId);

    @Query("""
            select s from AuthSession s
            where s.userId = :userId and s.revokedAt is null
              and s.createdAt <= :now and s.expiresAt > :now
            """)
    List<AuthSession> findActiveByUserId(@Param("userId") Long userId, @Param("now") Instant now);
}
