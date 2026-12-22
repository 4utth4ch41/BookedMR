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

import jakarta.persistence.LockModeType;

public interface AuthSessionRepository extends Repository<AuthSession, UUID> {

    AuthSession save(AuthSession entity);

    Optional<AuthSession> findById(UUID id);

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
