package com.bookedmr.backend.user.repository;


import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.bookedmr.backend.user.dto.UserDtos.UserSummary;
import com.bookedmr.backend.user.enums.UserStatus;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.enums.UserRole;

import jakarta.persistence.LockModeType;

public interface UserRepository extends Repository<User, Long> {

    User save(User entity);

    @Transactional(propagation = Propagation.MANDATORY)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where lower(u.username) = :username")
    Optional<User> findLockedByUsername(@Param("username") String normalizedUsername);

    @Query("select count(u) > 0 from User u where lower(u.username) = :username")
    boolean existsByUsername(@Param("username") String normalizedUsername);

    @Transactional(propagation = Propagation.MANDATORY)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findLockedByEmail(@Param("email") String email);

    Optional<User> findById(Long id);

    @Transactional(propagation = Propagation.MANDATORY)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findLockedById(Long id);

    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmailIgnoreCase(@Param("email") String email);

    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email)")
    boolean existsByEmailIgnoreCase(@Param("email") String email);

    List<User> findByRole(UserRole role);

    // ค้นหา กรอง และแบ่งหน้ารายชื่อผู้ใช้งาน
    @Query(
        value = """
            select new com.bookedmr.backend.user.dto.UserDtos$UserSummary(
                u.id,
                u.username,
                u.firstName,
                u.lastName,
                u.email,
                u.role,
                u.status,
                case when s.lockedAt is not null
                     then true else false end,
                u.createdAt
            )
            from User u
            left join UserLoginSecurity s on s.userId = u.id
            where (
                :pattern is null
                or lower(u.username) like lower(:pattern) escape '!'
                or lower(u.firstName) like lower(:pattern) escape '!'
                or lower(u.lastName) like lower(:pattern) escape '!'
                or lower(concat(concat(u.firstName, ' '), u.lastName))
                    like lower(:pattern) escape '!'
                or lower(u.email) like lower(:pattern) escape '!'
            )
            and (:role is null or u.role = :role)
            and (:status is null or u.status = :status)
            and (
                :locked is null
                or (:locked = true and s.lockedAt is not null)
                or (:locked = false and s.lockedAt is null)
            )
            """,
        countQuery = """
            select count(u)
            from User u
            left join UserLoginSecurity s on s.userId = u.id
            where (
                :pattern is null
                or lower(u.username) like lower(:pattern) escape '!'
                or lower(u.firstName) like lower(:pattern) escape '!'
                or lower(u.lastName) like lower(:pattern) escape '!'
                or lower(concat(concat(u.firstName, ' '), u.lastName))
                    like lower(:pattern) escape '!'
                or lower(u.email) like lower(:pattern) escape '!'
            )
            and (:role is null or u.role = :role)
            and (:status is null or u.status = :status)
            and (
                :locked is null
                or (:locked = true and s.lockedAt is not null)
                or (:locked = false and s.lockedAt is null)
            )
            """
    )
    Page<UserSummary> searchUsers(
            @Param("pattern") String pattern,
            @Param("role") UserRole role,
            @Param("status") UserStatus status,
            @Param("locked") Boolean locked,
            Pageable pageable
    );

}
