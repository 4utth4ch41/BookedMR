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
import com.bookedmr.backend.location.dto.BuildingDtos.*;
import com.bookedmr.backend.location.entity.Building;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.location.repository.BuildingRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class BuildingService {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9_-]+$");

    private final BuildingRepository buildings;
    private final AdminAccess admins;
    private final AuditLogRepository audits;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<BuildingResponse> list(Long actor, UUID sid, String query, LocationStatus status) {
        admins.lock(actor, sid, null, "BUILDING_LIST");
        String pattern = normalizeSearch(query);
        return buildings.search(pattern, status).stream()
                .map(b -> toResponse(b, buildings.countFloors(b.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public BuildingResponse detail(Long actor, UUID sid, Long id) {
        admins.lock(actor, sid, null, "BUILDING_DETAIL");
        Building building = buildings.findById(id)
                .orElseThrow(() -> LocationFailure.of(ApiStatus.NOT_FOUND, "NOT_FOUND"));
        return toResponse(building, buildings.countFloors(building.getId()));
    }

    public BuildingResponse create(Long actor, UUID sid, BuildingRequest request) {
        admins.lock(actor, sid, null, "BUILDING_CREATED");
        if (request == null) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        String code = normalizeCode(request.code());
        String name = validateText(request.name(), 1, 150);
        String description = normalizeDescription(request.description());
        int displayOrder = validateDisplayOrder(request.displayOrder());

        if (buildings.existsByCodeIgnoreCase(code)) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "BUILDING_CODE_CONFLICT");
        }

        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Building saved;
        try {
            saved = buildings.saveAndFlush(new Building(code, name, description, displayOrder, now));
        } catch (DataIntegrityViolationException ex) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "BUILDING_CODE_CONFLICT");
        }
        audit(actor, saved.getId(), "BUILDING_CREATED", Map.of("code", saved.getCode()));
        return toResponse(saved, 0L);
    }

    public BuildingResponse update(Long actor, UUID sid, Long id, BuildingRequest request) {
        admins.lock(actor, sid, null, "BUILDING_UPDATED");
        if (request == null) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        Building building = buildings.findLockedById(id)
                .orElseThrow(() -> LocationFailure.of(ApiStatus.NOT_FOUND, "NOT_FOUND"));

        String code = normalizeCode(request.code());
        String name = validateText(request.name(), 1, 150);
        String description = normalizeDescription(request.description());
        int displayOrder = validateDisplayOrder(request.displayOrder());

        if (buildings.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "BUILDING_CODE_CONFLICT");
        }

        building.setCode(code);
        building.setName(name);
        building.setDescription(description);
        building.setDisplayOrder(displayOrder);
        building.setUpdatedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        try {
            buildings.flush();
        } catch (DataIntegrityViolationException ex) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "BUILDING_CODE_CONFLICT");
        }
        audit(actor, building.getId(), "BUILDING_UPDATED", Map.of("code", building.getCode()));
        return toResponse(building, buildings.countFloors(building.getId()));
    }

    public BuildingResponse changeStatus(Long actor, UUID sid, Long id, StatusChangeRequest request) {
        admins.lock(actor, sid, null, "BUILDING_STATUS_CHANGED");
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
        // buildings -> floors -> meeting_rooms -> users -> bookings.
        Building building = buildings.findLockedById(id)
                .orElseThrow(() -> LocationFailure.of(ApiStatus.NOT_FOUND, "NOT_FOUND"));

        if (building.getStatus() == request.status()) {
            throw LocationFailure.of(ApiStatus.CONFLICT, "BUILDING_STATUS_UNCHANGED");
        }

        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (request.status() == LocationStatus.INACTIVE) {
            buildings.lockFloorIds(id);
            buildings.lockRoomIds(id);
            long activeBookings = buildings.countActiveBookings(id, now);
            if (activeBookings > 0) {
                throw new LocationFailure(ApiStatus.CONFLICT, "LOCATION_HAS_ACTIVE_BOOKINGS", activeBookings);
            }
        }

        building.setStatus(request.status());
        building.setUpdatedAt(now);
        String event = request.status() == LocationStatus.ACTIVE
                ? "BUILDING_ACTIVATED"
                : "BUILDING_DEACTIVATED";
        audit(actor, building.getId(), event, Map.of("reason", reason));
        return toResponse(building, buildings.countFloors(building.getId()));
    }

    private BuildingResponse toResponse(Building building, long floorCount) {
        String unavailableReason = building.getStatus() == LocationStatus.INACTIVE
                ? "BUILDING_INACTIVE"
                : null;
        return new BuildingResponse(
                building.getId(),
                building.getCode(),
                building.getName(),
                building.getDescription(),
                building.getDisplayOrder(),
                building.getStatus(),
                building.getStatus(),
                unavailableReason,
                floorCount,
                building.getCreatedAt(),
                building.getUpdatedAt()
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

    private String normalizeDescription(String value) {
        if (value == null) return null;
        String stripped = value.strip();
        if (stripped.isEmpty()) return null;
        if (stripped.codePoints().anyMatch(cp -> Character.isISOControl(cp) && cp != '\n' && cp != '\r' && cp != '\t')) {
            throw LocationFailure.of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
        }
        return stripped;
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

    private void audit(Long actor, Long buildingId, String event, Map<String, Object> metadata) {
        audits.append(new AuditLog(
                actor,
                AuditModule.M03,
                event,
                "BUILDING",
                buildingId.toString(),
                AuditOutcome.SUCCESS,
                metadata,
                clock.instant()
        ));
    }

    public static final class LocationFailure extends RuntimeException {
        public final ApiStatus status;
        public final String errorCode;
        public final Long activeBookingCount;

        public LocationFailure(ApiStatus status, String errorCode, Long activeBookingCount) {
            super(errorCode);
            this.status = status;
            this.errorCode = errorCode;
            this.activeBookingCount = activeBookingCount;
        }

        public static LocationFailure of(ApiStatus status, String errorCode) {
            return new LocationFailure(status, errorCode, null);
        }
    }
}
