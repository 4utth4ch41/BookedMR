package com.bookedmr.backend.room.controller;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.room.dto.MaintenanceDtos.*;
import com.bookedmr.backend.room.service.MaintenanceService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/rooms/{roomId}/maintenance")
@RequiredArgsConstructor
public class AdminRoomMaintenanceController {

    private final MaintenanceService maintenance;

    @GetMapping
    public ResponseEntity<MaintenancePageResponse> list(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long roomId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(maintenance.list(
                        actorId(actor),
                        sid(actor),
                        roomId,
                        page,
                        size
                ));
    }

    @PostMapping
    public ResponseEntity<MaintenanceResponse> create(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long roomId,
            @RequestBody MaintenanceRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(maintenance.create(
                        actorId(actor),
                        sid(actor),
                        roomId,
                        request
                ));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<MaintenanceResponse> update(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long roomId,
            @PathVariable Long id,
            @RequestBody MaintenanceRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(maintenance.update(
                        actorId(actor),
                        sid(actor),
                        roomId,
                        id,
                        request
                ));
    }

    @PostMapping("/{id}/revoke")
    public ResponseEntity<MaintenanceResponse> revoke(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long roomId,
            @PathVariable Long id,
            @RequestBody RevokeRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(maintenance.revoke(
                        actorId(actor),
                        sid(actor),
                        roomId,
                        id,
                        request
                ));
    }

    private Long actorId(Jwt actor) {
        return Long.valueOf(actor.getSubject());
    }

    private UUID sid(Jwt actor) {
        return UUID.fromString(
                actor.getClaimAsString("sid"));
    }
}
