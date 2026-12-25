package com.bookedmr.backend.room.service;

import java.time.Instant;
import java.util.Map;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;

final class EquipmentAudit {

    private EquipmentAudit() {}

    static void append(
            AuditLogRepository audits,
            Long actor,
            String event,
            String entityType,
            String entityId,
            Map<String, Object> metadata,
            Instant now
    ) {
        audits.append(new AuditLog(
                actor,
                AuditModule.M04,
                event,
                entityType,
                entityId,
                AuditOutcome.SUCCESS,
                metadata,
                now
        ));
    }
}
