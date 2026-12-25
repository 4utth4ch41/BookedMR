package com.bookedmr.backend.location.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.common.AdminActionReason;
import com.bookedmr.backend.common.ApiStatus;
import com.bookedmr.backend.location.dto.BuildingDtos.StatusChangeRequest;
import com.bookedmr.backend.location.dto.FloorDtos.*;
import com.bookedmr.backend.location.entity.Building;
import com.bookedmr.backend.location.entity.Floor;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.location.repository.BuildingRepository;
import com.bookedmr.backend.location.repository.FloorRepository;
import com.bookedmr.backend.location.service.BuildingService.LocationFailure;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class FloorService {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9_-]+$");

    private final BuildingRepository buildings;
    private final FloorRepository floors;
    private final AdminAccess admins;
    private final AuditLogRepository audits;
    private final Clock clock;

    public List<FloorResponse> list(Long actor, UUID sid, Long buildingId, String query, LocationStatus status) {
        admins.lock(actor, sid, null, "FLOOR_LIST");
        if (!buildings.existsById(buildingId)) {
            throw LocationFailure.of(ApiStatus.NOT_FOUND, "NOT_FOUND");
        }
        String pattern = normalizeSearch(query);
        return floors.search(buildingId, pattern, status).stream()
                .map(this::toResponse)
                .toList();
    }

    public FloorResponse create(Long actor, UUID sid, Long buildingId, FloorRequest request) {
        admins.lock(actor, sid, null, "FLOOR_CREATED");
        if (request == null) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        Building building = buildings.findLockedById(buildingId)
                .orElseThrow(() -> LocationFailure.of(ApiStatus.NOT_FOUND, "NOT_FOUND"));

        String code = normalizeCode(request.code());
        String name = validateText(request.name(), 1, 100);
        int displayOrder = validateDisplayOrder(request.displayOrder());

        if (floors.existsByBuildingIdAndCodeIgnoreCase(buildingId, code)) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "FLOOR_CODE_CONFLICT");
        }

        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Floor saved;
        try {
            saved = floors.saveAndFlush(new Floor(building, code, name, displayOrder, now));
        } catch (DataIntegrityViolationException ex) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "FLOOR_CODE_CONFLICT");
        }
        audit(actor, saved.getId(), "FLOOR_CREATED", Map.of("code", saved.getCode()));
        return toResponse(saved);
    }

    public FloorResponse update(Long actor, UUID sid, Long id, FloorRequest request) {
        admins.lock(actor, sid, null, "FLOOR_UPDATED");
        if (request == null) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        // Lock อาคารก่อนชั้น เพื่อรักษาลำดับเดียวกับ M04
        floors.lockParentBuildingShare(id)
                .orElseThrow(() -> LocationFailure.of(ApiStatus.NOT_FOUND, "NOT_FOUND"));

        Floor floor = floors.findLockedById(id)
                .orElseThrow(() -> LocationFailure.of(ApiStatus.NOT_FOUND, "NOT_FOUND"));

        String code = normalizeCode(request.code());
        String name = validateText(request.name(), 1, 100);
        int displayOrder = validateDisplayOrder(request.displayOrder());

        if (floors.existsByBuildingIdAndCodeIgnoreCaseAndIdNot(floor.getBuilding().getId(), code, id)) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "FLOOR_CODE_CONFLICT");
        }

        floor.setCode(code);
        floor.setName(name);
        floor.setDisplayOrder(displayOrder);
        floor.setUpdatedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        try {
            floors.flush();
        } catch (DataIntegrityViolationException ex) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "FLOOR_CODE_CONFLICT");
        }
        audit(actor, floor.getId(), "FLOOR_UPDATED", Map.of("code", floor.getCode()));
        return toResponse(floor);
    }

    public FloorResponse changeStatus(Long actor, UUID sid, Long id, StatusChangeRequest request) {
        admins.lock(actor, sid, null, "FLOOR_STATUS_CHANGED");
        if (request == null || request.status() == null || !Boolean.TRUE.equals(request.confirmed())) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        String reason;
        try {
            reason = AdminActionReason.validate(request.reason());
        } catch (IllegalArgumentException ex) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }

        // Strict lock order to prevent deadlocks with M04/M06:
        // buildings (FOR SHARE) -> floors (FOR UPDATE) -> meeting_rooms (FOR UPDATE).
        floors.lockParentBuildingShare(id)
                .orElseThrow(() -> LocationFailure.of(ApiStatus.NOT_FOUND, "NOT_FOUND"));
        Floor floor = floors.findLockedById(id)
                .orElseThrow(() -> LocationFailure.of(ApiStatus.NOT_FOUND, "NOT_FOUND"));

        if (floor.getStatus() == request.status()) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "FLOOR_STATUS_UNCHANGED");
        }

        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (request.status() == LocationStatus.INACTIVE) {
            floors.lockRoomIds(id);
            long activeBookings = floors.countActiveBookings(id, now);
            if (activeBookings > 0) {
                throw new LocationFailure(ApiStatus.CONFLICT, "LOCATION_HAS_ACTIVE_BOOKINGS", activeBookings);
            }
        }

        floor.setStatus(request.status());
        floor.setUpdatedAt(now);
        String event = request.status() == LocationStatus.ACTIVE
                ? "FLOOR_ACTIVATED"
                : "FLOOR_DEACTIVATED";
        audit(actor, floor.getId(), event, Map.of("reason", reason));
        return toResponse(floor);
    }

    private FloorResponse toResponse(Floor floor) {
        LocationStatus buildingStatus = floor.getBuilding().getStatus();
        LocationStatus effectiveStatus = (buildingStatus == LocationStatus.ACTIVE
                && floor.getStatus() == LocationStatus.ACTIVE)
                ? LocationStatus.ACTIVE
                : LocationStatus.INACTIVE;
        String unavailableReason = floor.getStatus() == LocationStatus.INACTIVE
                ? "FLOOR_INACTIVE"
                : buildingStatus == LocationStatus.INACTIVE
                        ? "BUILDING_INACTIVE"
                        : null;
        return new FloorResponse(
                floor.getId(),
                floor.getBuilding().getId(),
                floor.getCode(),
                floor.getName(),
                floor.getDisplayOrder(),
                floor.getStatus(),
                buildingStatus,
                effectiveStatus,
                unavailableReason,
                floor.getCreatedAt(),
                floor.getUpdatedAt()
        );
    }

    private String normalizeCode(String value) {
        if (value == null) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        String code = value.strip().toUpperCase(Locale.ROOT);
        if (code.isEmpty() || code.length() > 50 || !CODE_PATTERN.matcher(code).matches()) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        return code;
    }

    private String validateText(String value, int min, int max) {
        if (value == null) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        String normalized = value.strip();
        int length = normalized.codePointCount(0, normalized.length());
        if (normalized.isBlank()
                || length < min
                || length > max
                || normalized.codePoints().anyMatch(Character::isISOControl)) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        return normalized;
    }

    private int validateDisplayOrder(Integer value) {
        if (value == null) return 0;
        if (value < 0) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        return value;
    }

    private String normalizeSearch(String query) {
        if (query == null) return null;
        String stripped = query.strip();
        if (stripped.isEmpty()) return null;
        return "%" + stripped.toLowerCase(Locale.ROOT) + "%";
    }

    private void audit(Long actor, Long floorId, String event, Map<String, Object> metadata) {
        audits.append(new AuditLog(
                actor,
                AuditModule.M03,
                event,
                "FLOOR",
                floorId.toString(),
                AuditOutcome.SUCCESS,
                metadata,
                clock.instant()
        ));
    }
}
