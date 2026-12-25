package com.bookedmr.backend.location.dto;

import java.time.Instant;

import com.bookedmr.backend.location.enums.LocationStatus;

public final class FloorDtos {

    private FloorDtos() {}

    // buildingId is intentionally absent: floor ownership cannot change after creation.
    public record FloorRequest(
            String code,
            String name,
            Integer displayOrder
    ) {}

    public record FloorResponse(
            Long id,
            Long buildingId,
            String code,
            String name,
            Integer displayOrder,
            LocationStatus status,
            LocationStatus buildingStatus,
            LocationStatus effectiveStatus,
            String unavailableReason,
            Instant createdAt,
            Instant updatedAt
    ) {}
}
