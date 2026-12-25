package com.bookedmr.backend.room.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.TreeSet;
import java.util.HashMap;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.location.entity.Floor;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.location.repository.BuildingRepository;
import com.bookedmr.backend.location.repository.FloorRepository;
import com.bookedmr.backend.room.dto.RoomDtos.*;
import com.bookedmr.backend.room.entity.MeetingRoom;
import com.bookedmr.backend.room.repository.MeetingRoomRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class RoomService {

    private final MeetingRoomRepository rooms;
    private final BuildingRepository buildings;
    private final FloorRepository floors;
    private final AdminAccess admins;
    private final AuditLogRepository audits;
    private final RoomScheduleLock scheduleLock;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    // ========================================
    // 1. ค้นหาและแบ่งหน้ารายการห้องประชุม
    // ========================================

    public RoomPageResponse list(
            Long actor,
            UUID sid,
            String query,
            Long buildingId,
            Long floorId,
            LocationStatus status,
            Integer minCapacity,
            Long equipmentId,
            int page,
            int size
    ) {
        admins.lock(actor, sid, null, "ROOM_LIST");

        if (page < 0 || !Set.of(10, 25, 50, 100).contains(size)) {
            throw RoomFailure.invalidInput();
        }

        if (buildingId != null) RoomValidation.id(buildingId);
        if (floorId != null) RoomValidation.id(floorId);
        if (minCapacity != null) RoomValidation.capacity(minCapacity);
        if (equipmentId != null) RoomValidation.id(equipmentId);

        var pageable = PageRequest.of(
                page,
                size,
                Sort.by("displayOrder", "code", "id").ascending()
        );

        var result = rooms.search(
                RoomValidation.searchPattern(query),
                buildingId,
                floorId,
                status,
                minCapacity,
                equipmentId,
                pageable
        );

        return new RoomPageResponse(
                result.getContent().stream()
                        .map(this::toResponse)
                        .toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    // ========================================
    // 2. ดูรายละเอียดห้องประชุม
    // ========================================

    public RoomResponse detail(Long actor, UUID sid, Long id) {
        admins.lock(actor, sid, null, "ROOM_DETAIL");

        return toResponse(
                rooms.findById(RoomValidation.id(id))
                        .orElseThrow(RoomFailure::notFound)
        );
    }

    // ========================================
    // 3. สร้างห้องประชุม
    // ========================================

    public RoomResponse create(
            Long actor,
            UUID sid,
            CreateRoomRequest request
    ) {
        admins.lock(actor, sid, null, "ROOM_CREATED");

        if (request == null) throw RoomFailure.invalidInput();

        Long buildingId = RoomValidation.id(request.buildingId());
        Long floorId = RoomValidation.id(request.floorId());

        String code = RoomValidation.code(request.code());
        String name = RoomValidation.name(request.name());
        int capacity = RoomValidation.capacity(request.capacity());
        String description = RoomValidation.description(request.description());
        int displayOrder = RoomValidation.displayOrder(request.displayOrder());

        scheduleLock.lockShared();

        buildings.findLockedById(buildingId)
                .orElseThrow(RoomFailure::notFound);

        Floor floor = lockFloor(floorId, buildingId);

        if (rooms.existsByCodeIgnoreCase(code)) {
            throw RoomFailure.conflict("ROOM_CODE_CONFLICT");
        }

        MeetingRoom room = new MeetingRoom(
                floor,
                code,
                name,
                capacity,
                description,
                displayOrder,
                now()
        );

        try {
            room = rooms.saveAndFlush(room);
        } catch (DataIntegrityViolationException ex) {
            throw translateIntegrityFailure(ex);
        }

        audit(actor, room.getId(), "ROOM_CREATED", Map.of(
                "code", code,
                "buildingId", buildingId,
                "floorId", floorId
        ));

        return toResponse(room);
    }

    // ========================================
    // 4. แก้ไขข้อมูลห้องประชุม
    // ========================================

    public RoomResponse update(
            Long actor,
            UUID sid,
            Long id,
            UpdateRoomRequest request
    ) {
        admins.lock(actor, sid, null, "ROOM_UPDATED");

        if (request == null) throw RoomFailure.invalidInput();

        String code = RoomValidation.code(request.code());
        String name = RoomValidation.name(request.name());
        int capacity = RoomValidation.capacity(request.capacity());
        String description = RoomValidation.description(request.description());
        int displayOrder = RoomValidation.displayOrder(request.displayOrder());

        scheduleLock.lockShared();

        MeetingRoom room = lockRoom(id);

        if (rooms.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw RoomFailure.conflict("ROOM_CODE_CONFLICT");
        }

        Instant now = now();

        if (capacity < room.getCapacity()) {
            long conflicts = rooms.countCapacityConflicts(
                    id, capacity, now
            );

            if (conflicts > 0) {
                throw RoomFailure.bookingConflict(
                        "ROOM_CAPACITY_CONFLICT", conflicts
                );
            }
        }

        room.setCode(code);
        room.setName(name);
        room.setCapacity(capacity);
        room.setDescription(description);
        room.setDisplayOrder(displayOrder);
        room.setUpdatedAt(now);

        try {
            rooms.flush();
        } catch (DataIntegrityViolationException ex) {
            throw translateIntegrityFailure(ex);
        }

        audit(actor, id, "ROOM_UPDATED", Map.of(
                "code", code,
                "capacity", capacity
        ));

        return toResponse(room);
    }

    // ========================================
    // 5. เปิดและปิดใช้งานห้องประชุม
    // ========================================

    public RoomResponse changeStatus(
            Long actor,
            UUID sid,
            Long id,
            StatusChangeRequest request
    ) {
        admins.lock(actor, sid, null, "ROOM_STATUS_CHANGED");

        if (request == null || request.status() == null) {
            throw RoomFailure.invalidInput();
        }

        String reason = RoomValidation.confirmedReason(
                request.confirmed(), request.reason()
        );

        scheduleLock.lockShared();

        MeetingRoom room = lockRoom(id);

        if (room.getStatus() == request.status()) {
            throw RoomFailure.conflict("ROOM_STATUS_UNCHANGED");
        }

        Instant now = now();

        if (request.status() == LocationStatus.ACTIVE) {

            RoomValidation.code(room.getCode());
            RoomValidation.name(room.getName());
            RoomValidation.capacity(room.getCapacity());

            if (room.getFloor().getBuilding().getStatus()
                    != LocationStatus.ACTIVE) {
                throw RoomFailure.conflict("BUILDING_INACTIVE");
            }

            if (room.getFloor().getStatus()
                    != LocationStatus.ACTIVE) {
                throw RoomFailure.conflict("FLOOR_INACTIVE");
            }

            if (rooms.countEffectiveOpenDays(id) == 0) {
                throw RoomFailure.conflict(
                        "ROOM_HAS_NO_OPERATING_HOURS"
                );
            }

        } else {
            long activeBookings = rooms.countActiveBookings(id, now);

            if (activeBookings > 0) {
                throw RoomFailure.bookingConflict(
                        "ROOM_HAS_ACTIVE_BOOKINGS",
                        activeBookings
                );
            }
        }

        LocationStatus previous = room.getStatus();

        room.setStatus(request.status());
        room.setUpdatedAt(now);

        rooms.flush();

        String event = request.status() == LocationStatus.ACTIVE
                ? "ROOM_ACTIVATED"
                : "ROOM_DEACTIVATED";

        audit(actor, id, event, Map.of(
                "previousStatus", previous.name(),
                "newStatus", request.status().name(),
                "reason", reason
        ));

        return toResponse(room);
    }

    // ========================================
    // 6. ย้ายตำแหน่งห้องประชุม
    // ========================================

    public RoomResponse relocate(
            Long actor,
            UUID sid,
            Long id,
            RelocateRoomRequest request
    ) {
        admins.lock(actor, sid, null, "ROOM_RELOCATED");

        if (request == null) throw RoomFailure.invalidInput();

        Long targetBuildingId = RoomValidation.id(request.buildingId());
        Long targetFloorId = RoomValidation.id(request.floorId());

        String reason = RoomValidation.confirmedReason(
                request.confirmed(), request.reason()
        );

        scheduleLock.lockShared();

        RoomLocation source = readLocation(id);

        // Lock อาคารต้นทางและปลายทางตามลำดับ ID
        var buildingIds = new TreeSet<Long>();
        buildingIds.add(source.buildingId());
        buildingIds.add(targetBuildingId);

        for (Long buildingId : buildingIds) {
            buildings.findLockedById(buildingId)
                    .orElseThrow(RoomFailure::notFound);
        }

        // Lock ชั้นต้นทางและปลายทางตามลำดับ ID
        var floorIds = new TreeSet<Long>();
        floorIds.add(source.floorId());
        floorIds.add(targetFloorId);

        var lockedFloors = new HashMap<Long, Floor>();

        for (Long floorId : floorIds) {
            Long expectedBuilding = floorId.equals(source.floorId())
                    ? source.buildingId()
                    : targetBuildingId;

            lockedFloors.put(
                    floorId,
                    lockFloor(floorId, expectedBuilding)
            );
        }

        Floor targetFloor = lockedFloors.get(targetFloorId);

        if (!targetFloor.getBuilding().getId().equals(targetBuildingId)) {
            throw RoomFailure.invalidInput();
        }

        MeetingRoom room = rooms.findLockedById(id)
                .orElseThrow(RoomFailure::notFound);

        // ตรวจตำแหน่งอีกครั้งหลังได้รับ Lock
        if (!room.getFloor().getId().equals(source.floorId())) {
            throw RoomFailure.conflict("ROOM_LOCATION_CHANGED");
        }

        if (room.getStatus() != LocationStatus.INACTIVE) {
            throw RoomFailure.conflict("ROOM_MUST_BE_INACTIVE");
        }

        if (source.floorId().equals(targetFloorId)) {
            throw RoomFailure.conflict("ROOM_LOCATION_UNCHANGED");
        }

        if (rooms.countBookingHistory(id) > 0) {
            throw RoomFailure.conflict("ROOM_HAS_BOOKING_HISTORY");
        }

        room.setFloor(targetFloor);
        room.setUpdatedAt(now());

        rooms.flush();

        audit(actor, id, "ROOM_RELOCATED", Map.of(
                "previousBuildingId", source.buildingId(),
                "previousFloorId", source.floorId(),
                "newBuildingId", targetBuildingId,
                "newFloorId", targetFloorId,
                "reason", reason
        ));

        return toResponse(room);
    }

    // ========================================
    // Lock และ Helper Methods
    // ========================================

    private record RoomLocation(Long buildingId, Long floorId) {}

    private RoomLocation readLocation(Long id) {
        RoomValidation.id(id);

        var result = jdbc.query(
                """
                SELECT f.building_id, r.floor_id
                FROM meeting_rooms r
                JOIN floors f ON f.id = r.floor_id
                WHERE r.id = ?
                """,
                (rs, rowNum) -> new RoomLocation(
                        rs.getLong("building_id"),
                        rs.getLong("floor_id")
                ),
                id
        );

        if (result.isEmpty()) {
            throw RoomFailure.notFound();
        }

        return result.getFirst();
    }

    private Floor lockFloor(Long floorId, Long buildingId) {

        // ตรวจ FK ก่อน Lock เพื่อไม่ Lock อาคารผิดลำดับ
        var actual = jdbc.query(
                "SELECT building_id FROM floors WHERE id = ?",
                (rs, rowNum) -> rs.getLong(1),
                floorId
        );

        if (actual.isEmpty()) throw RoomFailure.notFound();

        if (!actual.getFirst().equals(buildingId)) {
            throw RoomFailure.invalidInput();
        }

        Floor floor = floors.findLockedById(floorId)
                .orElseThrow(RoomFailure::notFound);

        if (!floor.getBuilding().getId().equals(buildingId)) {
            throw RoomFailure.invalidInput();
        }

        return floor;
    }

    private MeetingRoom lockRoom(Long id) {
        RoomLocation location = readLocation(id);

        buildings.findLockedById(location.buildingId())
                .orElseThrow(RoomFailure::notFound);

        lockFloor(location.floorId(), location.buildingId());

        MeetingRoom room = rooms.findLockedById(id)
                .orElseThrow(RoomFailure::notFound);

        if (!room.getFloor().getId().equals(location.floorId())) {
            throw RoomFailure.conflict("ROOM_LOCATION_CHANGED");
        }

        return room;
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private RuntimeException translateIntegrityFailure(
            DataIntegrityViolationException ex
    ) {
        Throwable cause = ex;

        while (cause != null) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
                String constraint = violation.getConstraintName();

                if ("uq_meeting_rooms_code_ci".equals(constraint)
                        || "uq_rooms_floor_code".equals(constraint)) {
                    return RoomFailure.conflict("ROOM_CODE_CONFLICT");
                }
            }

            cause = cause.getCause();
        }

        return ex;
    }

    private RoomResponse toResponse(MeetingRoom room) {
        Floor floor = room.getFloor();
        var building = floor.getBuilding();

        String unavailableReason = null;

        if (room.getStatus() == LocationStatus.INACTIVE) {
            unavailableReason = "ROOM_INACTIVE";
        } else if (building.getStatus() == LocationStatus.INACTIVE) {
            unavailableReason = "BUILDING_INACTIVE";
        } else if (floor.getStatus() == LocationStatus.INACTIVE) {
            unavailableReason = "FLOOR_INACTIVE";
        }

        LocationStatus effectiveStatus = unavailableReason == null
                ? LocationStatus.ACTIVE
                : LocationStatus.INACTIVE;

        return new RoomResponse(
                room.getId(),
                building.getId(),
                building.getCode(),
                building.getName(),
                floor.getId(),
                floor.getCode(),
                floor.getName(),
                room.getCode(),
                room.getName(),
                room.getCapacity(),
                room.getDescription(),
                room.getDisplayOrder(),
                room.getImagePath() != null
                        && !room.getImagePath().isBlank(),
                room.getStatus(),
                building.getStatus(),
                floor.getStatus(),
                effectiveStatus,
                unavailableReason,
                room.getCreatedAt(),
                room.getUpdatedAt()
        );
    }

    private void audit(
            Long actor,
            Long roomId,
            String event,
            Map<String, Object> metadata
    ) {
        audits.append(new AuditLog(
                actor,
                AuditModule.M04,
                event,
                "MEETING_ROOM",
                roomId.toString(),
                AuditOutcome.SUCCESS,
                metadata,
                clock.instant()
        ));
    }
}
