package com.bookedmr.backend.audit.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import com.bookedmr.backend.audit.entity.AuditLog;

public interface AuditLogRepository extends Repository<AuditLog, Long>, AuditLogAppender {

    Page<AuditLog> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    Page<AuditLog> findByActorUserIdOrderByCreatedAtDescIdDesc(Long actorUserId, Pageable pageable);

    Page<AuditLog> findByEventTypeOrderByCreatedAtDescIdDesc(String eventType, Pageable pageable);

    // เวลาเข้าสู่ระบบสำเร็จล่าสุดของบัญชี
    @Query("""
        select max(a.createdAt)
        from AuditLog a
        where a.entityType = 'USER'
          and a.entityId = :userId
          and a.module = com.bookedmr.backend.audit.enums.AuditModule.M01
          and a.eventType = 'LOGIN'
          and a.outcome = com.bookedmr.backend.audit.enums.AuditOutcome.SUCCESS
        """)
    Optional<Instant> findLastSuccessfulLogin(
            @Param("userId") String userId);

    // ประวัติที่เกี่ยวข้องกับบัญชีเป้าหมายเท่านั้น
    @Query("""
        select a from AuditLog a
        where a.entityType = 'USER'
          and a.entityId = :userId
          and a.module in (
              com.bookedmr.backend.audit.enums.AuditModule.M01,
              com.bookedmr.backend.audit.enums.AuditModule.M02
          )
          and (:eventType is null or a.eventType = :eventType)
        order by a.createdAt desc, a.id desc
        """)
    Page<AuditLog> findUserHistory(
            @Param("userId") String userId,
            @Param("eventType") String eventType,
            Pageable pageable);
}
