package com.bookedmr.backend.location.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.location.dto.BuildingDtos.*;
import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.location.service.BuildingService;
import com.bookedmr.backend.location.service.BuildingService.LocationFailure;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/buildings")
@RequiredArgsConstructor
public class AdminBuildingController {

    private final BuildingService buildings;

    @GetMapping
    public ResponseEntity<List<BuildingResponse>> list(
            @AuthenticationPrincipal Jwt actor,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "status", required = false) LocationStatus status
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(buildings.list(actorId(actor), sid(actor), query, status));
    }

    @GetMapping("/{id}")
    public ResponseEntity<BuildingResponse> detail(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(buildings.detail(actorId(actor), sid(actor), id));
    }

    @PostMapping
    public ResponseEntity<BuildingResponse> create(
            @AuthenticationPrincipal Jwt actor,
            @RequestBody BuildingRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(buildings.create(actorId(actor), sid(actor), request));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<BuildingResponse> update(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody BuildingRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(buildings.update(actorId(actor), sid(actor), id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<BuildingResponse> changeStatus(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody StatusChangeRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(buildings.changeStatus(actorId(actor), sid(actor), id, request));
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
