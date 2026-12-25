package com.bookedmr.backend.room.service;

import java.io.InputStream;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.common.ApiStatus;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.room.entity.MeetingRoom;
import com.bookedmr.backend.room.repository.MeetingRoomRepository;
import com.bookedmr.backend.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class RoomImageService {

    private final RoomImageStorage images;
    private final RoomService roomService;
    private final RoomScheduleLock scheduleLock;
    private final MeetingRoomRepository rooms;
    private final AdminAccess admins;
    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final AuditLogRepository audits;
    private final Clock clock;

    public record ImageResponse(Long roomId, boolean hasImage) {}

    // ตรวจสอบสิทธิ์ Admin ก่อนประมวลผลรูปภาพ
    public ImageResponse upload(
            Long actor,
            UUID sid,
            Long roomId,
            InputStream input,
            String mime
    ) {
        admins.lock(actor, sid, null, "ROOM_IMAGE_UPDATED");

        MeetingRoom room = lockRoom(roomId);

        byte[] jpeg = images.normalize(input, mime);

        UUID previous = reference(room);

        UUID next = images.replace(previous, jpeg);

        room.setImagePath(next.toString());
        room.setUpdatedAt(clock.instant()
                .truncatedTo(ChronoUnit.MICROS));

        rooms.flush();

        audit(actor, roomId,
                previous == null
                        ? "ROOM_IMAGE_UPLOADED"
                        : "ROOM_IMAGE_REPLACED");

        return new ImageResponse(roomId, true);
    }

    // ลบเฉพาะรูปภาพ ไม่ลบข้อมูลห้องประชุม
    public ImageResponse remove(
            Long actor, UUID sid, Long roomId
    ) {
        admins.lock(actor, sid, null, "ROOM_IMAGE_REMOVED");

        MeetingRoom room = lockRoom(roomId);

        UUID previous = reference(room);

        if (previous == null) {
            return new ImageResponse(roomId, false);
        }

        images.replace(previous, null);

        room.setImagePath(null);
        room.setUpdatedAt(clock.instant()
                .truncatedTo(ChronoUnit.MICROS));

        rooms.flush();

        audit(actor, roomId, "ROOM_IMAGE_REMOVED");

        return new ImageResponse(roomId, false);
    }

    // Admin สามารถดูรูปของห้องที่ปิดใช้งานได้
    public byte[] adminRead(
            Long actor, UUID sid, Long roomId
    ) {
        admins.lock(actor, sid, null, "ROOM_IMAGE_READ");

        return images.read(reference(lockRoom(roomId)));
    }

    // ผู้ใช้งานทั่วไปดูได้เฉพาะห้องที่เปิดใช้งาน
    public byte[] read(
            Long actor, UUID sid, Long roomId
    ) {
        users.findLockedById(actor)
                .orElseThrow(() -> RoomFailure.of(
                        ApiStatus.UNAUTHORIZED, "UNAUTHORIZED"));

        var now = clock.instant();

        if (sessions.liveRole(sid, actor, now, now).isEmpty()) {
            throw RoomFailure.of(
                    ApiStatus.UNAUTHORIZED, "UNAUTHORIZED");
        }

        MeetingRoom room = lockRoom(roomId);

        if (room.getStatus() != LocationStatus.ACTIVE
                || room.getFloor().getStatus() != LocationStatus.ACTIVE
                || room.getFloor().getBuilding().getStatus()
                        != LocationStatus.ACTIVE) {
            throw RoomFailure.notFound();
        }

        return images.read(reference(room));
    }

    private MeetingRoom lockRoom(Long roomId) {
        scheduleLock.lockShared();
        return roomService.lockRoom(roomId);
    }

    private UUID reference(MeetingRoom room) {
        String value = room.getImagePath();

        if (value == null || value.isBlank()) return null;

        try {
            UUID ref = UUID.fromString(value);

            if (!ref.toString().equals(value)) {
                throw new IllegalArgumentException();
            }

            return ref;
        } catch (IllegalArgumentException ex) {
            throw RoomFailure.of(
                    ApiStatus.UNAVAILABLE, "UNAVAILABLE");
        }
    }

    private void audit(Long actor, Long roomId, String event) {
        audits.append(new AuditLog(
                actor,
                AuditModule.M04,
                event,
                "MEETING_ROOM",
                roomId.toString(),
                AuditOutcome.SUCCESS,
                Map.of(),
                clock.instant()
        ));
    }
}
