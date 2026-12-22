package com.bookedmr.backend.audit.entity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "audit_logs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_user_id", updatable = false)
    private Long actorUserId;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "module",
        nullable = false,
        length = 10,
        updatable = false
    )
    private AuditModule module;

    @Column(
        name = "event_type",
        nullable = false,
        length = 80,
        updatable = false
    )
    private String eventType;

    @Column(
        name = "entity_type",
        length = 50,
        updatable = false
    )
    private String entityType;

    @Column(
        name = "entity_id",
        length = 100,
        updatable = false
    )
    private String entityId;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "outcome",
        nullable = false,
        length = 20,
        updatable = false
    )
    private AuditOutcome outcome;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(
        name = "metadata",
        columnDefinition = "jsonb",
        updatable = false
    )
    @Getter(AccessLevel.NONE)
    private Map<String, Object> metadata;

    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    private Instant createdAt;

    public AuditLog(
            Long actorUserId,
            AuditModule module,
            String eventType,
            String entityType,
            String entityId,
            AuditOutcome outcome,
            Map<String, Object> metadata,
            Instant now
    ) {
        this.actorUserId = actorUserId;
        this.module = Objects.requireNonNull(module);
        this.outcome = Objects.requireNonNull(outcome);

        this.eventType = validateRequiredText(
                eventType, 80, "eventType"
        );

        this.entityType = validateOptionalText(
                entityType, 50, "entityType"
        );

        this.entityId = validateOptionalText(
                entityId, 100, "entityId"
        );

        this.metadata = metadata == null
                ? null
                : new LinkedHashMap<>(metadata);

        this.createdAt = Objects.requireNonNull(now)
                .truncatedTo(ChronoUnit.MICROS);
    }

    public Map<String, Object> getMetadata() {
        return metadata == null
                ? null
                : Collections.unmodifiableMap(
                        new LinkedHashMap<>(metadata)
                );
    }

    private static String validateRequiredText(
            String value,
            int maxLength,
            String fieldName
    ) {
        if (value == null
                || value.isBlank()
                || value.length() > maxLength) {
            throw new IllegalArgumentException(
                    "Invalid " + fieldName
            );
        }

        return value;
    }

    private static String validateOptionalText(
            String value,
            int maxLength,
            String fieldName
    ) {
        if (value == null) {
            return null;
        }

        return validateRequiredText(
                value, maxLength, fieldName
        );
    }
}