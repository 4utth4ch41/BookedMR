package com.bookedmr.backend.auth.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.auth.entity.AccountActivationToken;

import jakarta.persistence.LockModeType;

public interface AccountActivationTokenRepository extends Repository<AccountActivationToken, Long> {

    AccountActivationToken save(AccountActivationToken entity);

    Optional<AccountActivationToken> findByTokenHash(String tokenHash);

    // Read only the owner ID before locking the user. Never cache stale token state.
    @Query("select t.userId from AccountActivationToken t where t.tokenHash = :hash")
    Optional<Long> findOwnerId(@Param("hash") String hash);

    @Transactional(propagation = Propagation.MANDATORY)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AccountActivationToken> findLockedByTokenHash(String tokenHash);

    @Query("""
            select t from AccountActivationToken t
            where t.userId = :userId and t.usedAt is null and t.revokedAt is null
            """)
    Optional<AccountActivationToken> findOutstandingByUserId(@Param("userId") Long userId);

    @Query("select max(t.createdAt) from AccountActivationToken t where t.userId = :userId")
    Optional<Instant> findLatestCreatedAtByUserId(@Param("userId") Long userId);

    @Query("""
            select count(t) from AccountActivationToken t
            where t.userId = :userId
              and t.purpose = com.bookedmr.backend.auth.enums.ActivationTokenPurpose.RESEND_INVITATION
              and t.createdAt >= :startInclusive and t.createdAt < :endExclusive
            """)
    long countResendInvitationsByUserId(
            @Param("userId") Long userId,
            @Param("startInclusive") Instant startInclusive,
            @Param("endExclusive") Instant endExclusive);
}
