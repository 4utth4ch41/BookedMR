package com.bookedmr.backend.room.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.room.dto.EquipmentDtos.*;
import com.bookedmr.backend.room.entity.Equipment;
import com.bookedmr.backend.room.repository.EquipmentRepository;
import com.bookedmr.backend.room.repository.RoomEquipmentRepository;
import com.bookedmr.backend.auth.service.AdminAccess;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class EquipmentService {

    private final EquipmentRepository equipment;
    private final RoomEquipmentRepository assignments;
    private final AdminAccess admins;
    private final AuditLogRepository audits;
    private final Clock clock;

    public EquipmentPageResponse list(
            Long actor, UUID sid,
            String q, LocationStatus status,
            int page, int size
    ) {
        admins.lock(actor, sid, null, "EQUIPMENT_LIST");

        if (page < 0 || !Set.of(10, 25, 50, 100).contains(size)) {
            throw RoomFailure.invalidInput();
        }

        var pageable = PageRequest.of(
                page, size,
                Sort.by("code", "id").ascending()
        );

        var result = equipment.search(
                RoomValidation.searchPattern(q),
                status,
                pageable
        );

        return new EquipmentPageResponse(
                result.getContent().stream()
                        .map(this::toResponse).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    public EquipmentResponse create(
            Long actor, UUID sid,
            CreateEquipmentRequest request
    ) {
        admins.lock(actor, sid, null, "EQUIPMENT_CREATED");

        String code = RoomValidation.code(request.code());
        String name = RoomValidation.name(request.name());
        String description =
                RoomValidation.description(request.description());

        if (equipment.existsByCodeIgnoreCase(code)) {
            throw RoomFailure.conflict("EQUIPMENT_CODE_CONFLICT");
        }

        if (equipment.existsByNameIgnoreCase(name)) {
            throw RoomFailure.conflict("EQUIPMENT_NAME_CONFLICT");
        }

        var entity = new Equipment(
                code, name, description, now()
        );

        entity = save(entity);

        audit(actor, "EQUIPMENT_CREATED", entity,
                Map.of("code", code, "name", name));

        return toResponse(entity);
    }

    public EquipmentResponse update(
            Long actor, UUID sid, Long id,
            UpdateEquipmentRequest request
    ) {
        admins.lock(actor, sid, null, "EQUIPMENT_UPDATED");

        String code = RoomValidation.code(request.code());
        String name = RoomValidation.name(request.name());
        String description =
                RoomValidation.description(request.description());

        var entity = lock(id);

        if (equipment.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw RoomFailure.conflict("EQUIPMENT_CODE_CONFLICT");
        }

        if (equipment.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw RoomFailure.conflict("EQUIPMENT_NAME_CONFLICT");
        }

        String previousCode = entity.getCode();
        String previousName = entity.getName();

        entity.setCode(code);
        entity.setName(name);
        entity.setDescription(description);
        entity.setUpdatedAt(now());

        entity = save(entity);

        audit(actor, "EQUIPMENT_UPDATED", entity, Map.of(
                "previousCode", previousCode,
                "newCode", code,
                "previousName", previousName,
                "newName", name
        ));

        return toResponse(entity);
    }

    public EquipmentResponse changeStatus(
            Long actor, UUID sid, Long id,
            EquipmentStatusRequest request
    ) {
        admins.lock(actor, sid, null, "EQUIPMENT_STATUS_CHANGED");

        if (request.status() == null) {
            throw RoomFailure.invalidInput();
        }

        String reason = RoomValidation.confirmedReason(
                request.confirmed(), request.reason()
        );

        var entity = lock(id);
        var previous = entity.getStatus();

        if (previous == request.status()) {
            throw RoomFailure.conflict("EQUIPMENT_STATUS_UNCHANGED");
        }

        entity.setStatus(request.status());
        entity.setUpdatedAt(now());

        entity = save(entity);

        String event = request.status() == LocationStatus.ACTIVE
                ? "EQUIPMENT_ACTIVATED"
                : "EQUIPMENT_DEACTIVATED";

        audit(actor, event, entity, Map.of(
                "previousStatus", previous.name(),
                "newStatus", request.status().name(),
                "reason", reason
        ));

        return toResponse(entity);
    }

    private Equipment lock(Long id) {
        RoomValidation.id(id);

        return equipment.findLockedById(id)
                .orElseThrow(RoomFailure::notFound);
    }

    private Equipment save(Equipment entity) {
        try {
            return equipment.saveAndFlush(entity);

        } catch (DataIntegrityViolationException failure) {
            Throwable cause = failure;

            while (cause != null) {
                if (cause instanceof
                    org.hibernate.exception.ConstraintViolationException ex) {

                    String constraint = ex.getConstraintName();

                    if ("uq_equipment_code_ci".equals(constraint)) {
                        throw RoomFailure.conflict(
                                "EQUIPMENT_CODE_CONFLICT");
                    }

                    if ("uq_equipment_name".equals(constraint)) {
                        throw RoomFailure.conflict(
                                "EQUIPMENT_NAME_CONFLICT");
                    }
                }

                cause = cause.getCause();
            }

            throw failure;
        }
    }

    private EquipmentResponse toResponse(Equipment entity) {
        return new EquipmentResponse(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getDescription(),
                entity.getStatus(),
                assignments.countAssignedRooms(entity.getId()),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private void audit(
            Long actor, String event,
            Equipment entity, Map<String, Object> metadata
    ) {
        EquipmentAudit.append(
                audits, actor, event, "EQUIPMENT",
                entity.getId().toString(), metadata, now()
        );
    }
}
