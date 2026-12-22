package com.bookedmr.backend.auth.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.auth.entity.UserLoginSecurity;

import jakarta.persistence.LockModeType;

public interface UserLoginSecurityRepository extends Repository<UserLoginSecurity, Long> {

    UserLoginSecurity save(UserLoginSecurity entity);

    Optional<UserLoginSecurity> findByUserId(Long userId);

    @Transactional(propagation = Propagation.MANDATORY)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<UserLoginSecurity> findLockedByUserId(Long userId);
}
