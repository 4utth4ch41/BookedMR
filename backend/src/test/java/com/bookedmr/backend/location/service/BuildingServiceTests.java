package com.bookedmr.backend.location.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.common.ApiStatus;
import com.bookedmr.backend.location.dto.BuildingDtos.*;
import com.bookedmr.backend.location.entity.Building;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.location.repository.BuildingRepository;
import com.bookedmr.backend.location.service.BuildingService.LocationFailure;

class BuildingServiceTests {

    private static final Instant NOW = Instant.parse("2026-12-25T03:00:00Z");
    private static final Long ACTOR = 1L;
    private static final UUID SID = UUID.randomUUID();

    private BuildingRepository buildings;
    private AdminAccess admins;
    private AuditLogRepository audits;
    private BuildingService service;

    @BeforeEach
    void setUp() {
        buildings = mock(BuildingRepository.class);
        admins = mock(AdminAccess.class);
        audits = mock(AuditLogRepository.class);
        service = new BuildingService(buildings, admins, audits, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Building existing(Long id, String code, LocationStatus status) {
        Building b = new Building(code, "Main Building", null, 0, NOW);
        ReflectionTestUtils.setField(b, "id", id);
        b.setStatus(status);
        return b;
    }

    @Test
    void createNormalizesCodeAndAuditsM03() {
        when(buildings.existsByCodeIgnoreCase("BLD-01")).thenReturn(false);
        when(buildings.saveAndFlush(any(Building.class))).thenAnswer(inv -> {
            Building b = inv.getArgument(0);
            ReflectionTestUtils.setField(b, "id", 10L);
            return b;
        });

        BuildingResponse res = service.create(ACTOR, SID,
                new BuildingRequest("  bld-01  ", "  Main Building  ", "  Note  ", null));

        assertEquals(10L, res.id());
        assertEquals("BLD-01", res.code());
        assertEquals("Main Building", res.name());
        assertEquals("Note", res.description());
        assertEquals(0, res.displayOrder());
        assertEquals(LocationStatus.ACTIVE, res.status());
        assertEquals(LocationStatus.ACTIVE, res.effectiveStatus());
        assertNull(res.unavailableReason());

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(audits).append(captor.capture());
        assertEquals(AuditModule.M03, captor.getValue().getModule());
        assertEquals("BUILDING_CREATED", captor.getValue().getEventType());
    }

    @Test
    void createRejectsInvalidInputAndDuplicateCode() {
        assertThrows(LocationFailure.class, () -> service.create(ACTOR, SID,
                new BuildingRequest("bad code!", "Name", null, 0)));
        assertThrows(LocationFailure.class, () -> service.create(ACTOR, SID,
                new BuildingRequest("A".repeat(51), "Name", null, 0)));
        assertThrows(LocationFailure.class, () -> service.create(ACTOR, SID,
                new BuildingRequest("BLD-01", "Name", null, -1)));

        when(buildings.existsByCodeIgnoreCase("BLD-01")).thenReturn(true);
        LocationFailure conflict = assertThrows(LocationFailure.class, () -> service.create(ACTOR, SID,
                new BuildingRequest("bld-01", "Name", null, 0)));
        assertEquals(ApiStatus.CONFLICT, conflict.status);
        assertEquals("BUILDING_CODE_CONFLICT", conflict.errorCode);
    }

    @Test
    void createTranslatesConcurrentUniqueViolationToConflict() {
        when(buildings.existsByCodeIgnoreCase("BLD-02")).thenReturn(false);
        when(buildings.saveAndFlush(any(Building.class))).thenThrow(new DataIntegrityViolationException("dup"));

        LocationFailure failure = assertThrows(LocationFailure.class, () -> service.create(ACTOR, SID,
                new BuildingRequest("BLD-02", "Building 2", null, 1)));
        assertEquals(ApiStatus.CONFLICT, failure.status);
        assertEquals("BUILDING_CODE_CONFLICT", failure.errorCode);
    }

    @Test
    void deactivateLocksHierarchyAndBlocksWhenActiveBookingsExist() {
        Building building = existing(5L, "BLD-A", LocationStatus.ACTIVE);
        when(buildings.findLockedById(5L)).thenReturn(Optional.of(building));
        when(buildings.lockFloorIds(5L)).thenReturn(List.of(1L, 2L));
        when(buildings.lockRoomIds(5L)).thenReturn(List.of(10L));
        when(buildings.countActiveBookings(5L, NOW)).thenReturn(3L);

        LocationFailure failure = assertThrows(LocationFailure.class, () -> service.changeStatus(
                ACTOR, SID, 5L, new StatusChangeRequest(LocationStatus.INACTIVE, "Renovation work", true)));

        assertEquals(ApiStatus.CONFLICT, failure.status);
        assertEquals("LOCATION_HAS_ACTIVE_BOOKINGS", failure.errorCode);
        assertEquals(3L, failure.activeBookingCount);
        assertEquals(LocationStatus.ACTIVE, building.getStatus());

        InOrder order = inOrder(buildings);
        order.verify(buildings).findLockedById(5L);
        order.verify(buildings).lockFloorIds(5L);
        order.verify(buildings).lockRoomIds(5L);
        order.verify(buildings).countActiveBookings(5L, NOW);
        verify(audits, never()).append(any());
    }

    @Test
    void changeStatusRequiresConfirmationAndValidReason() {
        assertThrows(LocationFailure.class, () -> service.changeStatus(
                ACTOR, SID, 5L, new StatusChangeRequest(LocationStatus.INACTIVE, "Valid reason", false)));
        assertThrows(LocationFailure.class, () -> service.changeStatus(
                ACTOR, SID, 5L, new StatusChangeRequest(LocationStatus.INACTIVE, "no", true)));
    }
}
