package com.bookedmr.backend.room.service;

import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.room.dto.OperatingHoursDtos.*;
import com.bookedmr.backend.room.entity.*;
import com.bookedmr.backend.room.repository.*;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class OperatingHoursService {

    private final AdminAccess admins;
    private final RoomScheduleLock scheduleLock;
    private final RoomService rooms;
    private final DefaultOperatingHoursRepository globals;
    private final RoomOperatingHoursRepository overrides;
    private final OperatingHoursProtection protection;
    private final AuditLogRepository audits;
    private final Clock clock;

    public List<HoursResponse> globalHours(
            Long actor, UUID sid
    ) {

        admins.lock(actor, sid, null, "GLOBAL_HOURS_READ");

        scheduleLock.lockShared();

        return readWeek(null);
    }

    public HoursResponse updateGlobal(
            Long actor,
            UUID sid,
            Integer dayOfWeek,
            HoursRequest request
    ) {

        admins.lock(actor, sid, null, "GLOBAL_HOURS_UPDATED");

        short day = OperatingHoursValidation.day(dayOfWeek);
        OperatingHoursValidation.validate(request);

        scheduleLock.lockExclusive();

        Instant now = now();

        var row = globals.findById(day)
                .orElseGet(() -> new DefaultOperatingHours(day));

        row.configure(
                request.openTime(),
                request.closeTime(),
                request.closed(),
                now
        );

        globals.saveAndFlush(row);

        protection.verify(null, day, now);

        audit(
                actor,
                "GLOBAL_HOURS_UPDATED",
                "DEFAULT_OPERATING_HOURS",
                Short.toString(day),
                request,
                day,
                now
        );

        return effective(null, day);
    }

    public List<HoursResponse> roomHours(
            Long actor,
            UUID sid,
            Long roomId
    ) {

        admins.lock(actor, sid, null, "ROOM_HOURS_READ");

        scheduleLock.lockShared();

        rooms.lockRoom(RoomValidation.id(roomId));

        return readWeek(roomId);
    }

    public HoursResponse updateRoom(
            Long actor,
            UUID sid,
            Long roomId,
            Integer dayOfWeek,
            HoursRequest request
    ) {

        admins.lock(actor, sid, null, "ROOM_HOURS_UPDATED");

        short day = OperatingHoursValidation.day(dayOfWeek);
        OperatingHoursValidation.validate(request);

        scheduleLock.lockShared();

        MeetingRoom room =
                rooms.lockRoom(RoomValidation.id(roomId));

        Instant now = now();

        var id = new RoomOperatingHoursId(roomId, day);

        var row = overrides.findById(id)
                .orElseGet(() ->
                        new RoomOperatingHours(room, day));

        row.configure(
                request.openTime(),
                request.closeTime(),
                request.closed(),
                now
        );

        overrides.saveAndFlush(row);

        protection.verify(roomId, day, now);

        audit(
                actor,
                "ROOM_HOURS_UPDATED",
                "MEETING_ROOM",
                roomId.toString(),
                request,
                day,
                now
        );

        return effective(roomId, day);
    }

    public HoursResponse resetRoom(
            Long actor,
            UUID sid,
            Long roomId,
            Integer dayOfWeek
    ) {

        admins.lock(actor, sid, null, "ROOM_HOURS_RESET");

        short day = OperatingHoursValidation.day(dayOfWeek);

        scheduleLock.lockShared();

        rooms.lockRoom(RoomValidation.id(roomId));

        var id = new RoomOperatingHoursId(roomId, day);

        if (overrides.existsById(id)) {

            Instant now = now();

            overrides.deleteById(id);
            overrides.flush();

            protection.verify(roomId, day, now);

            audit(
                    actor,
                    "ROOM_HOURS_RESET",
                    "MEETING_ROOM",
                    roomId.toString(),
                    null,
                    day,
                    now
            );
        }

        return effective(roomId, day);
    }

    private List<HoursResponse> readWeek(Long roomId) {

        List<HoursResponse> result = new ArrayList<>(7);

        for (short day = 1; day <= 7; day++) {
            result.add(effective(roomId, day));
        }

        return List.copyOf(result);
    }

    private HoursResponse effective(
            Long roomId, short day
    ) {

        if (roomId != null) {

            var override = overrides.findById(
                    new RoomOperatingHoursId(roomId, day));

            if (override.isPresent()) {

                var row = override.get();

                return new HoursResponse(
                        day,
                        row.getOpenTime(),
                        row.getCloseTime(),
                        row.isClosed(),
                        HoursSource.ROOM_OVERRIDE
                );
            }
        }

        return globals.findById(day)
                .map(row -> new HoursResponse(
                        day,
                        row.getOpenTime(),
                        row.getCloseTime(),
                        row.isClosed(),
                        HoursSource.GLOBAL
                ))
                .orElseGet(() -> new HoursResponse(
                        day,
                        null,
                        null,
                        true,
                        HoursSource.UNCONFIGURED
                ));
    }

    private Instant now() {
        return clock.instant()
                .truncatedTo(ChronoUnit.MICROS);
    }

    private void audit(
            Long actor,
            String event,
            String entityType,
            String entityId,
            HoursRequest request,
            short day,
            Instant now
    ) {

        Map<String, Object> metadata = new LinkedHashMap<>();

        metadata.put("dayOfWeek", day);

        if (request != null) {

            metadata.put("closed", request.closed());

            if (!request.closed()) {
                metadata.put(
                        "openTime",
                        request.openTime().toString()
                );

                metadata.put(
                        "closeTime",
                        request.closeTime().toString()
                );
            }
        }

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
