package com.bookedmr.backend.room.dto;

import java.time.Instant;
import java.util.List;

public final class MaintenanceDtos {

    private MaintenanceDtos() {}

    public enum MaintenanceStatus {
        SCHEDULED,
        IN_PROGRESS,
        COMPLETED,
        REVOKED
    }

    public record MaintenanceRequest(
            Instant startAt,
            Instant endAt,
            String reason
    ) {}

    public record RevokeRequest(
            String reason,
            Boolean confirmed
    ) {}

    public record MaintenanceResponse(
            Long id,
            Long roomId,
            Instant startAt,
            Instant endAt,
            String reason,
            MaintenanceStatus status,
            Long createdBy,
            Instant createdAt,
            Long revokedBy,
            Instant revokedAt
    ) {}

    public record MaintenancePageResponse(
            List<MaintenanceResponse> content,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}
}
