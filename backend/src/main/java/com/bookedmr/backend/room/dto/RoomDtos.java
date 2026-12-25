package com.bookedmr.backend.room.dto;

import java.time.Instant;
import java.util.List;

import com.bookedmr.backend.location.enums.LocationStatus;

public final class RoomDtos {

    private RoomDtos() {}

    // ข้อมูลสำหรับสร้างห้องประชุม
    public record CreateRoomRequest(
            Long buildingId,
            Long floorId,
            String code,
            String name,
            Integer capacity,
            String description,
            Integer displayOrder
    ) {}

    // ข้อมูลสำหรับแก้ไขรายละเอียดทั่วไป
    // ไม่อนุญาตให้เปลี่ยนตำแหน่งหรือสถานะผ่าน DTO นี้
    public record UpdateRoomRequest(
            String code,
            String name,
            Integer capacity,
            String description,
            Integer displayOrder
    ) {}

    // ข้อมูลสำหรับเปิดหรือปิดใช้งานห้อง
    public record StatusChangeRequest(
            LocationStatus status,
            String reason,
            Boolean confirmed
    ) {}

    // ข้อมูลสำหรับย้ายตำแหน่งห้อง
    public record RelocateRoomRequest(
            Long buildingId,
            Long floorId,
            String reason,
            Boolean confirmed
    ) {}

    // ข้อมูลห้องประชุมสำหรับแสดงผล
    public record RoomResponse(
            Long id,
            Long buildingId,
            String buildingCode,
            String buildingName,
            Long floorId,
            String floorCode,
            String floorName,
            String code,
            String name,
            Integer capacity,
            String description,
            Integer displayOrder,
            boolean hasImage,
            LocationStatus status,
            LocationStatus buildingStatus,
            LocationStatus floorStatus,
            LocationStatus effectiveStatus,
            String unavailableReason,
            Instant createdAt,
            Instant updatedAt
    ) {}

    // ข้อมูลรายการห้องประชุมแบบแบ่งหน้า
    public record RoomPageResponse(
            List<RoomResponse> content,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}

    // ข้อมูลข้อผิดพลาดและจำนวนรายการจองที่ได้รับผลกระทบ
    public record RoomErrorResponse(
            String errorCode,
            Long activeBookingCount
    ) {}
}
