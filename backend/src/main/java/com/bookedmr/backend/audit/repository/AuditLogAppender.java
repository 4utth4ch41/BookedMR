package com.bookedmr.backend.audit.repository;

import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.entity.AuditLog;

public interface AuditLogAppender {

    @Transactional
    void append(AuditLog entry);
}
