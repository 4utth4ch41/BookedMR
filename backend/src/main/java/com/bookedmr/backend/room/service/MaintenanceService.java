package com.bookedmr.backend.room.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.common.AdminActionReason;
import com.bookedmr.backend.room.dto.MaintenanceDtos.*;
import com.bookedmr.backend.room.entity.MeetingRoom;
import com.bookedmr.backend.room.entity.RoomUnavailability;
import com.bookedmr.backend.room.repository.RoomUnavailabilityRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class MaintenanceService {

    private static final ZoneId BANGKOK =
            ZoneId.of("Asia/Bangkok");

    private final AdminAccess admins;
    private final RoomScheduleLock scheduleLock;
    private final RoomService rooms;
    private final RoomUnavailabilityRepository maintenance;
    private final AuditLogRepository audits;
    private final Clock clock;

    public MaintenancePageResponse list(
            Long actor,
            UUID sid,
            Long roomId,
            int page,
            int size
    ) {
        lockRoom(actor, sid, roomId, "MAINTENANCE_LIST");

        if (page < 0 || !Set.of(10, 25, 50, 100).contains(size)) {
            throw RoomFailure.invalidInput();
        }

        Instant now = now();

        var result = maintenance.findAllByRoomId(
                roomId,
                PageRequest.of(
                        page,
                        size,
                        Sort.by(
                                Sort.Direction.DESC,
                                "startAt",
                                "id"
                        )
                )
        );

        return new MaintenancePageResponse(
                result.getContent().stream()
                        .map(row -> response(row, now))
                        .toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    public MaintenanceResponse create(
            Long actor,
            UUID sid,
            Long roomId,
            MaintenanceRequest request
    ) {
        MeetingRoom room = lockRoom(
                actor, sid, roomId, "MAINTENANCE_CREATED");

        Instant now = now();
        String reason = validate(request, now);

        verifyConflicts(roomId, request, null, now);

        var row = new RoomUnavailability(
                room,
                request.startAt(),
                request.endAt(),
                reason,
                actor,
                now
        );

        row = save(row);

        audit(actor, row, "MAINTENANCE_CREATED", Map.of(
                "roomId", roomId,
                "startAt", row.getStartAt().toString(),
                "endAt", row.getEndAt().toString(),
                "reason", reason
        ), now);

        return response(row, now);
    }

    public MaintenanceResponse update(
            Long actor,
            UUID sid,
            Long roomId,
            Long id,
            MaintenanceRequest request
    ) {
        lockRoom(actor, sid, roomId, "MAINTENANCE_UPDATED");

        Instant now = now();
        var row = find(roomId, id);

        if (status(row, now) != MaintenanceStatus.SCHEDULED) {
            throw RoomFailure.conflict(
                    "MAINTENANCE_NOT_EDITABLE");
        }

        String reason = validate(request, now);

        verifyConflicts(roomId, request, id, now);

        var previous = Map.of(
                "startAt", row.getStartAt().toString(),
                "endAt", row.getEndAt().toString(),
                "reason", row.getReason()
        );

        row.setStartAt(request.startAt());
        row.setEndAt(request.endAt());
        row.setReason(reason);

        row = save(row);

        audit(actor, row, "MAINTENANCE_UPDATED", Map.of(
                "roomId", roomId,
                "previous", previous,
                "current", Map.of(
                        "startAt", row.getStartAt().toString(),
                        "endAt", row.getEndAt().toString(),
                        "reason", reason
                )
        ), now);

        return response(row, now);
    }

    public MaintenanceResponse revoke(
            Long actor,
            UUID sid,
            Long roomId,
            Long id,
            RevokeRequest request
    ) {
        lockRoom(actor, sid, roomId, "MAINTENANCE_REVOKED");

        if (request == null) {
            throw RoomFailure.invalidInput();
        }

        String reason = RoomValidation.confirmedReason(
                request.confirmed(),
                request.reason()
        );

        Instant now = now();
        var row = find(roomId, id);

        var previous = status(row, now);

        if (previous == MaintenanceStatus.COMPLETED
                || previous == MaintenanceStatus.REVOKED) {

            throw RoomFailure.conflict(
                    "MAINTENANCE_NOT_REVOCABLE");
        }

        row.setRevokedAt(now);
        row.setRevokedBy(actor);

        row = save(row);

        audit(actor, row, "MAINTENANCE_REVOKED", Map.of(
                "roomId", roomId,
                "previousStatus", previous.name(),
                "reason", reason
        ), now);

        return response(row, now);
    }

    private MeetingRoom lockRoom(
            Long actor,
            UUID sid,
            Long roomId,
            String event
    ) {
        admins.lock(actor, sid, null, event);

        scheduleLock.lockShared();

        return rooms.lockRoom(RoomValidation.id(roomId));
    }

    private RoomUnavailability find(Long roomId, Long id) {

        return maintenance.findByIdAndRoomId(
                RoomValidation.id(id),
                roomId
        ).orElseThrow(RoomFailure::notFound);
    }

    private String validate(
            MaintenanceRequest request,
            Instant now
    ) {
        if (request == null
                || request.startAt() == null
                || request.endAt() == null
                || request.startAt().isBefore(now)
                || !request.endAt().isAfter(request.startAt())
                || !validSlot(request.startAt())
                || !validSlot(request.endAt())) {

            throw RoomFailure.invalidInput();
        }

        try {
            return AdminActionReason.validate(request.reason());
        } catch (IllegalArgumentException ex) {
            throw RoomFailure.invalidInput();
        }
    }

    private boolean validSlot(Instant instant) {

        var time = instant.atZone(BANGKOK);

        return (time.getMinute() == 0
                    || time.getMinute() == 30)
                && time.getSecond() == 0
                && time.getNano() == 0;
    }

    private void verifyConflicts(
            Long roomId,
            MaintenanceRequest request,
            Long excludeId,
            Instant now
    ) {
        if (maintenance.countOverlaps(
                roomId,
                request.startAt(),
                request.endAt(),
                excludeId
        ) > 0) {
            throw RoomFailure.conflict(
                    "MAINTENANCE_OVERLAP");
        }

        long conflicts = maintenance.countBookingConflicts(
                roomId,
                request.startAt(),
                request.endAt(),
                now
        );

        if (conflicts > 0) {
            throw RoomFailure.bookingConflict(
                    "MAINTENANCE_BOOKING_CONFLICT",
                    conflicts
            );
        }
    }

    private RoomUnavailability save(RoomUnavailability row) {

        try {
            return maintenance.saveAndFlush(row);

        } catch (DataIntegrityViolationException ex) {

            Throwable cause = ex;

            while (cause != null) {

                if (cause instanceof
                        org.hibernate.exception.ConstraintViolationException v
                        && "ex_room_unavailability_overlap"
                                .equals(v.getConstraintName())) {

                    throw RoomFailure.conflict(
                            "MAINTENANCE_OVERLAP");
                }

                cause = cause.getCause();
            }

            throw ex;
        }
    }

    private MaintenanceStatus status(
            RoomUnavailability row,
            Instant now
    ) {
        if (row.getRevokedAt() != null) {
            return MaintenanceStatus.REVOKED;
        }

        if (!now.isBefore(row.getEndAt())) {
            return MaintenanceStatus.COMPLETED;
        }

        if (now.isBefore(row.getStartAt())) {
            return MaintenanceStatus.SCHEDULED;
        }

        return MaintenanceStatus.IN_PROGRESS;
    }

    private MaintenanceResponse response(
            RoomUnavailability row,
            Instant now
    ) {
        return new MaintenanceResponse(
                row.getId(),
                row.getRoom().getId(),
                row.getStartAt(),
                row.getEndAt(),
                row.getReason(),
                status(row, now),
                row.getCreatedBy(),
                row.getCreatedAt(),
                row.getRevokedBy(),
                row.getRevokedAt()
        );
    }

    private void audit(
            Long actor,
            RoomUnavailability row,
            String event,
            Map<String, Object> metadata,
            Instant now
    ) {
        EquipmentAudit.append(
                audits,
                actor,
                event,
                "ROOM_UNAVAILABILITY",
                row.getId().toString(),
                metadata,
                now
        );
    }

    private Instant now() {
        return clock.instant()
                .truncatedTo(ChronoUnit.MICROS);
    }
}
