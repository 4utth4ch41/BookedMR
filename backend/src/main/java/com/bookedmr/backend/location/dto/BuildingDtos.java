package com.bookedmr.backend.location.dto;

import java.time.Instant;

import com.bookedmr.backend.location.enums.LocationStatus;

public final class BuildingDtos {

    private BuildingDtos() {}

    public record BuildingRequest(
            String code,
            String name,
            String description,
            Integer displayOrder
    ) {}

    public record StatusChangeRequest(
            LocationStatus status,
            String reason,
            Boolean confirmed
    ) {}

    public record BuildingResponse(
            Long id,
            String code,
            String name,
            String description,
            Integer displayOrder,
            LocationStatus status,
            LocationStatus effectiveStatus,
            String unavailableReason,
            long floorCount,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record ConflictResponse(
            String errorCode,
            Long activeBookingCount
    ) {}
}
