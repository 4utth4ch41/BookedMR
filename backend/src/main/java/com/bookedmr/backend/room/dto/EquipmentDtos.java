package com.bookedmr.backend.room.dto;

import java.time.Instant;
import java.util.List;

import com.bookedmr.backend.location.enums.LocationStatus;

public final class EquipmentDtos {

    private EquipmentDtos() {}

    public record CreateEquipmentRequest(
            String code,
            String name,
            String description
    ) {}

    public record UpdateEquipmentRequest(
            String code,
            String name,
            String description
    ) {}

    public record EquipmentStatusRequest(
            LocationStatus status,
            String reason,
            Boolean confirmed
    ) {}

    public record EquipmentResponse(
            Long id,
            String code,
            String name,
            String description,
            LocationStatus status,
            long assignedRoomCount,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record EquipmentPageResponse(
            List<EquipmentResponse> content,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}

    public record AssignEquipmentRequest(
            Integer quantity
    ) {}

    public record RoomEquipmentResponse(
            Long roomId,
            Long equipmentId,
            String code,
            String name,
            Integer quantity,
            LocationStatus status,
            Instant createdAt,
            Instant updatedAt
    ) {}
}
