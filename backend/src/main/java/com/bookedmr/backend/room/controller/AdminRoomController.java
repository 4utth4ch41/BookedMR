package com.bookedmr.backend.room.controller;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.room.dto.RoomDtos.*;
import com.bookedmr.backend.room.service.RoomService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/rooms")
@RequiredArgsConstructor
public class AdminRoomController {

    private final RoomService rooms;

    // 1. ค้นหา กรอง และแบ่งหน้ารายการห้องประชุม
    @GetMapping
    public ResponseEntity<RoomPageResponse> list(
            @AuthenticationPrincipal Jwt actor,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(required = false) Long buildingId,
            @RequestParam(required = false) Long floorId,
            @RequestParam(required = false) LocationStatus status,
            @RequestParam(required = false) Integer minCapacity,
            @RequestParam(required = false) Long equipmentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(rooms.list(
                        actorId(actor),
                        sid(actor),
                        query,
                        buildingId,
                        floorId,
                        status,
                        minCapacity,
                        equipmentId,
                        page,
                        size
                ));
    }

    // 2. ดูรายละเอียดห้องประชุม
    @GetMapping("/{id}")
    public ResponseEntity<RoomResponse> detail(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(rooms.detail(
                        actorId(actor), sid(actor), id
                ));
    }

    // 3. สร้างห้องประชุม
    @PostMapping
    public ResponseEntity<RoomResponse> create(
            @AuthenticationPrincipal Jwt actor,
            @RequestBody CreateRoomRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(rooms.create(
                        actorId(actor), sid(actor), request
                ));
    }

    // 4. แก้ไขรายละเอียดห้องประชุม
    @PatchMapping("/{id}")
    public ResponseEntity<RoomResponse> update(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody UpdateRoomRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(rooms.update(
                        actorId(actor), sid(actor), id, request
                ));
    }

    // 5. เปิดหรือปิดใช้งานห้องประชุม
    @PatchMapping("/{id}/status")
    public ResponseEntity<RoomResponse> changeStatus(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody StatusChangeRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(rooms.changeStatus(
                        actorId(actor), sid(actor), id, request
                ));
    }

    // 6. ย้ายตำแหน่งห้องประชุม
    @PostMapping("/{id}/relocate")
    public ResponseEntity<RoomResponse> relocate(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody RelocateRoomRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(rooms.relocate(
                        actorId(actor), sid(actor), id, request
                ));
    }

    private Long actorId(Jwt actor) {
        return Long.valueOf(actor.getSubject());
    }

    private UUID sid(Jwt actor) {
        return UUID.fromString(
                actor.getClaimAsString("sid")
        );
    }
}
