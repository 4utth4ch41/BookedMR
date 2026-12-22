package com.bookedmr.backend.audit.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import com.bookedmr.backend.audit.entity.AuditLog;

public interface AuditLogRepository extends Repository<AuditLog, Long>, AuditLogAppender {

    Page<AuditLog> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    Page<AuditLog> findByActorUserIdOrderByCreatedAtDescIdDesc(Long actorUserId, Pageable pageable);

    Page<AuditLog> findByEventTypeOrderByCreatedAtDescIdDesc(String eventType, Pageable pageable);
}
