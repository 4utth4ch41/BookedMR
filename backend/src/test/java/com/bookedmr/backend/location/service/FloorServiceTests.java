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
import org.springframework.test.util.ReflectionTestUtils;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.common.ApiStatus;
import com.bookedmr.backend.location.dto.BuildingDtos.StatusChangeRequest;
import com.bookedmr.backend.location.dto.FloorDtos.*;
import com.bookedmr.backend.location.entity.Building;
import com.bookedmr.backend.location.entity.Floor;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.location.repository.BuildingRepository;
import com.bookedmr.backend.location.repository.FloorRepository;
import com.bookedmr.backend.location.service.BuildingService.LocationFailure;

class FloorServiceTests {

    private static final Instant NOW = Instant.parse("2026-12-25T03:00:00Z");
    private static final Long ACTOR = 1L;
    private static final UUID SID = UUID.randomUUID();

    private BuildingRepository buildings;
    private FloorRepository floors;
    private AdminAccess admins;
    private AuditLogRepository audits;
    private FloorService service;

    @BeforeEach
    void setUp() {
        buildings = mock(BuildingRepository.class);
        floors = mock(FloorRepository.class);
        admins = mock(AdminAccess.class);
        audits = mock(AuditLogRepository.class);
        service = new FloorService(buildings, floors, admins, audits, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Building building(Long id, LocationStatus status) {
        Building b = new Building("BLD-A", "Building A", null, 0, NOW);
        ReflectionTestUtils.setField(b, "id", id);
        b.setStatus(status);
        return b;
    }

    private Floor floor(Long id, Building b, String code, LocationStatus status) {
        Floor f = new Floor(b, code, "Floor 1", 0, NOW);
        ReflectionTestUtils.setField(f, "id", id);
        f.setStatus(status);
        return f;
    }

    @Test
    void createNormalizesCodeAndComputesEffectiveStatus() {
        Building inactiveBuilding = building(1L, LocationStatus.INACTIVE);
        when(buildings.findLockedById(1L)).thenReturn(Optional.of(inactiveBuilding));
        when(floors.existsByBuildingIdAndCodeIgnoreCase(1L, "FL-01")).thenReturn(false);
        when(floors.saveAndFlush(any(Floor.class))).thenAnswer(inv -> {
            Floor f = inv.getArgument(0);
            ReflectionTestUtils.setField(f, "id", 20L);
            return f;
        });

        FloorResponse res = service.create(ACTOR, SID, 1L, new FloorRequest(" fl-01 ", " Floor 1 ", null));

        assertEquals(20L, res.id());
        assertEquals(1L, res.buildingId());
        assertEquals("FL-01", res.code());
        assertEquals(LocationStatus.ACTIVE, res.status());
        assertEquals(LocationStatus.INACTIVE, res.effectiveStatus());
        assertEquals("BUILDING_INACTIVE", res.unavailableReason());

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(audits).append(captor.capture());
        assertEquals(AuditModule.M03, captor.getValue().getModule());
        assertEquals("FLOOR_CREATED", captor.getValue().getEventType());
    }

    @Test
    void createRejectsDuplicateCodeWithinSameBuilding() {
        when(buildings.findLockedById(1L)).thenReturn(Optional.of(building(1L, LocationStatus.ACTIVE)));
        when(floors.existsByBuildingIdAndCodeIgnoreCase(1L, "FL-01")).thenReturn(true);

        LocationFailure failure = assertThrows(LocationFailure.class, () -> service.create(
                ACTOR, SID, 1L, new FloorRequest("fl-01", "Floor 1", 0)));
        assertEquals(ApiStatus.CONFLICT, failure.status);
        assertEquals("FLOOR_CODE_CONFLICT", failure.errorCode);
    }

    @Test
    void activateAllowedWhileBuildingIsInactive() {
        Building inactiveBuilding = building(1L, LocationStatus.INACTIVE);
        Floor f = floor(10L, inactiveBuilding, "FL-01", LocationStatus.INACTIVE);
        when(floors.lockParentBuildingShare(10L)).thenReturn(Optional.of(1L));
        when(floors.findLockedById(10L)).thenReturn(Optional.of(f));

        FloorResponse res = service.changeStatus(
                ACTOR, SID, 10L, new StatusChangeRequest(LocationStatus.ACTIVE, "Ready for use", true));

        assertEquals(LocationStatus.ACTIVE, res.status());
        assertEquals(LocationStatus.INACTIVE, res.effectiveStatus());
        assertEquals("BUILDING_INACTIVE", res.unavailableReason());
        verify(audits).append(any(AuditLog.class));
    }

    @Test
    void deactivateLocksHierarchyAndBlocksWhenActiveBookingsExist() {
        Building activeBuilding = building(1L, LocationStatus.ACTIVE);
        Floor f = floor(10L, activeBuilding, "FL-01", LocationStatus.ACTIVE);
        when(floors.lockParentBuildingShare(10L)).thenReturn(Optional.of(1L));
        when(floors.findLockedById(10L)).thenReturn(Optional.of(f));
        when(floors.lockRoomIds(10L)).thenReturn(List.of(100L));
        when(floors.countActiveBookings(10L, NOW)).thenReturn(2L);

        LocationFailure failure = assertThrows(LocationFailure.class, () -> service.changeStatus(
                ACTOR, SID, 10L, new StatusChangeRequest(LocationStatus.INACTIVE, "Maintenance", true)));

        assertEquals(ApiStatus.CONFLICT, failure.status);
        assertEquals("LOCATION_HAS_ACTIVE_BOOKINGS", failure.errorCode);
        assertEquals(2L, failure.activeBookingCount);
        assertEquals(LocationStatus.ACTIVE, f.getStatus());

        InOrder order = inOrder(floors);
        order.verify(floors).lockParentBuildingShare(10L);
        order.verify(floors).findLockedById(10L);
        order.verify(floors).lockRoomIds(10L);
        order.verify(floors).countActiveBookings(10L, NOW);
        verify(audits, never()).append(any());
    }
}
