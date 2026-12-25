package com.bookedmr.backend.room.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.room.dto.EquipmentDtos.*;
import com.bookedmr.backend.room.service.RoomEquipmentService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/rooms/{roomId}/equipment")
@RequiredArgsConstructor
public class AdminRoomEquipmentController {

    private final RoomEquipmentService service;

    @GetMapping
    public ResponseEntity<List<RoomEquipmentResponse>> list(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long roomId
    ) {
        var result = service.list(
                actorId(actor), sessionId(actor), roomId
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    @PutMapping("/{equipmentId}")
    public ResponseEntity<RoomEquipmentResponse> assign(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long roomId,
            @PathVariable Long equipmentId,
            @RequestBody AssignEquipmentRequest request
    ) {
        var result = service.assign(
                actorId(actor), sessionId(actor),
                roomId, equipmentId, request
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    @DeleteMapping("/{equipmentId}")
    public ResponseEntity<Void> remove(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long roomId,
            @PathVariable Long equipmentId
    ) {
        service.remove(
                actorId(actor), sessionId(actor),
                roomId, equipmentId
        );

        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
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
