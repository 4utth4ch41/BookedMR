package com.bookedmr.backend.location.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.location.dto.BuildingDtos.ConflictResponse;
import com.bookedmr.backend.location.dto.BuildingDtos.StatusChangeRequest;
import com.bookedmr.backend.location.dto.FloorDtos.*;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.location.service.BuildingService.LocationFailure;
import com.bookedmr.backend.location.service.FloorService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminFloorController {

    private final FloorService floors;

    @GetMapping("/buildings/{buildingId}/floors")
    public ResponseEntity<List<FloorResponse>> list(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long buildingId,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "status", required = false) LocationStatus status
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(floors.list(actorId(actor), sid(actor), buildingId, query, status));
    }

    @PostMapping("/buildings/{buildingId}/floors")
    public ResponseEntity<FloorResponse> create(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long buildingId,
            @RequestBody FloorRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(floors.create(actorId(actor), sid(actor), buildingId, request));
    }

    @PatchMapping("/floors/{id}")
    public ResponseEntity<FloorResponse> update(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody FloorRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(floors.update(actorId(actor), sid(actor), id, request));
    }

    @PatchMapping("/floors/{id}/status")
    public ResponseEntity<FloorResponse> changeStatus(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody StatusChangeRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(floors.changeStatus(actorId(actor), sid(actor), id, request));
    }

    @ExceptionHandler(LocationFailure.class)
    public ResponseEntity<ConflictResponse> handleFailure(LocationFailure ex) {
        return ResponseEntity.status(ex.status.getStatus())
                .cacheControl(CacheControl.noStore())
                .body(new ConflictResponse(ex.errorCode, ex.activeBookingCount));
    }

    private Long actorId(Jwt actor) {
        return Long.valueOf(actor.getSubject());
    }

    private UUID sid(Jwt actor) {
        return UUID.fromString(actor.getClaimAsString("sid"));
    }
}
