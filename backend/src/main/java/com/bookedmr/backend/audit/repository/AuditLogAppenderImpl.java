package com.bookedmr.backend.audit.repository;

import com.bookedmr.backend.audit.entity.AuditLog;

import jakarta.persistence.EntityManager;

class AuditLogAppenderImpl implements AuditLogAppender {

    private final EntityManager entityManager;

    AuditLogAppenderImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void append(AuditLog entry) {
        if (entry.getId() != null) {
            throw new IllegalArgumentException("Only new audit entries can be appended");
        }
        entityManager.persist(entry);
    }
}
