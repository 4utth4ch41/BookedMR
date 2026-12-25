package com.bookedmr.backend.room.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.location.repository.BuildingRepository;
import com.bookedmr.backend.location.repository.FloorRepository;
import com.bookedmr.backend.room.dto.EquipmentDtos.*;
import com.bookedmr.backend.room.entity.MeetingRoom;
import com.bookedmr.backend.room.entity.RoomEquipment;
import com.bookedmr.backend.room.repository.*;
import com.bookedmr.backend.auth.service.AdminAccess;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class RoomEquipmentService {

    private final MeetingRoomRepository rooms;
    private final EquipmentRepository equipment;
    private final RoomEquipmentRepository assignments;
    private final BuildingRepository buildings;
    private final FloorRepository floors;
    private final AdminAccess admins;
    private final AuditLogRepository audits;
    private final RoomScheduleLock scheduleLock;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public List<RoomEquipmentResponse> list(
            Long actor, UUID sid, Long roomId
    ) {
        admins.lock(actor, sid, null, "ROOM_EQUIPMENT_LIST");
        RoomValidation.id(roomId);

        if (!rooms.existsById(roomId)) {
            throw RoomFailure.notFound();
        }

        return assignments.findAllByRoomId(roomId)
                .stream().map(this::toResponse).toList();
    }

    public RoomEquipmentResponse assign(
            Long actor, UUID sid,
            Long roomId, Long equipmentId,
            AssignEquipmentRequest request
    ) {
        admins.lock(actor, sid, null, "ROOM_EQUIPMENT_ASSIGNED");

        RoomValidation.id(roomId);
        RoomValidation.id(equipmentId);

        Integer quantity = request.quantity();

        if (quantity == null || quantity < 1) {
            throw RoomFailure.invalidInput();
        }

        scheduleLock.lockShared();

        var room = lockRoom(roomId);

        var item = equipment.findLockedById(equipmentId)
                .orElseThrow(RoomFailure::notFound);

        var existing = assignments.findLockedAssignment(
                roomId, equipmentId
        );

        if (item.getStatus() != LocationStatus.ACTIVE) {
            throw RoomFailure.conflict("EQUIPMENT_INACTIVE");
        }

        RoomEquipment assignment;
        String event;
        int previousQuantity;

        if (existing.isPresent()) {
            assignment = existing.get();
            previousQuantity = assignment.getQuantity();

            assignment.setQuantity(quantity);
            assignment.setUpdatedAt(now());

            event = "ROOM_EQUIPMENT_UPDATED";

        } else {
            assignment = new RoomEquipment(
                    room, item, quantity, now()
            );

            previousQuantity = 0;
            event = "ROOM_EQUIPMENT_ASSIGNED";
        }

        assignment = assignments.saveAndFlush(assignment);

        audit(actor, event, roomId, Map.of(
                "equipmentId", equipmentId,
                "previousQuantity", previousQuantity,
                "newQuantity", quantity
        ));

        return toResponse(assignment);
    }

    public void remove(
            Long actor, UUID sid,
            Long roomId, Long equipmentId
    ) {
        admins.lock(actor, sid, null, "ROOM_EQUIPMENT_REMOVED");

        RoomValidation.id(roomId);
        RoomValidation.id(equipmentId);

        scheduleLock.lockShared();
        lockRoom(roomId);

        equipment.findLockedById(equipmentId)
                .orElseThrow(RoomFailure::notFound);

        var assignment = assignments.findLockedAssignment(
                roomId, equipmentId
        ).orElseThrow(RoomFailure::notFound);

        int previousQuantity = assignment.getQuantity();

        assignments.delete(assignment);
        assignments.flush();

        audit(actor, "ROOM_EQUIPMENT_REMOVED", roomId, Map.of(
                "equipmentId", equipmentId,
                "previousQuantity", previousQuantity
        ));
    }

    private MeetingRoom lockRoom(Long roomId) {

        var locations = jdbc.query("""
                SELECT f.building_id, r.floor_id
                FROM meeting_rooms r
                JOIN floors f ON f.id = r.floor_id
                WHERE r.id = ?
                """,
                (rs, row) -> new RoomLocation(
                        rs.getLong("building_id"),
                        rs.getLong("floor_id")
                ),
                roomId
        );

        if (locations.isEmpty()) {
            throw RoomFailure.notFound();
        }

        var location = locations.getFirst();

        buildings.findLockedById(location.buildingId())
                .orElseThrow(RoomFailure::notFound);

        var floor = floors.findLockedById(location.floorId())
                .orElseThrow(RoomFailure::notFound);

        if (!floor.getBuilding().getId()
                .equals(location.buildingId())) {
            throw RoomFailure.conflict("ROOM_LOCATION_CHANGED");
        }

        var room = rooms.findLockedById(roomId)
                .orElseThrow(RoomFailure::notFound);

        if (!room.getFloor().getId()
                .equals(location.floorId())) {
            throw RoomFailure.conflict("ROOM_LOCATION_CHANGED");
        }

        return room;
    }

    private RoomEquipmentResponse toResponse(
            RoomEquipment assignment
    ) {
        var item = assignment.getEquipment();

        return new RoomEquipmentResponse(
                assignment.getId().getRoomId(),
                assignment.getId().getEquipmentId(),
                item.getCode(),
                item.getName(),
                assignment.getQuantity(),
                item.getStatus(),
                assignment.getCreatedAt(),
                assignment.getUpdatedAt()
        );
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private void audit(
            Long actor, String event,
            Long roomId, Map<String, Object> metadata
    ) {
        EquipmentAudit.append(
                audits, actor, event, "MEETING_ROOM",
                roomId.toString(), metadata, now()
        );
    }

    private record RoomLocation(
            Long buildingId, Long floorId
    ) {}
}
