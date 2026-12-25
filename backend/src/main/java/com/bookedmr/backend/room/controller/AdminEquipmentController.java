package com.bookedmr.backend.room.controller;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.room.dto.EquipmentDtos.*;
import com.bookedmr.backend.room.service.EquipmentService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/equipment")
@RequiredArgsConstructor
public class AdminEquipmentController {

    private final EquipmentService service;

    @GetMapping
    public ResponseEntity<EquipmentPageResponse> list(
            @AuthenticationPrincipal Jwt actor,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) LocationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        var result = service.list(
                actorId(actor), sessionId(actor),
                q, status, page, size
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    @PostMapping
    public ResponseEntity<EquipmentResponse> create(
            @AuthenticationPrincipal Jwt actor,
            @RequestBody CreateEquipmentRequest request
    ) {
        var result = service.create(
                actorId(actor), sessionId(actor), request
        );

        return ResponseEntity.status(201)
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<EquipmentResponse> update(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody UpdateEquipmentRequest request
    ) {
        var result = service.update(
                actorId(actor), sessionId(actor),
                id, request
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<EquipmentResponse> changeStatus(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody EquipmentStatusRequest request
    ) {
        var result = service.changeStatus(
                actorId(actor), sessionId(actor),
                id, request
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    private Long actorId(Jwt actor) {
        return Long.valueOf(actor.getSubject());
    }

    private UUID sessionId(Jwt actor) {
        return UUID.fromString(
                actor.getClaimAsString("sid")
        );
    }
}
