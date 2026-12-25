package com.bookedmr.backend.room.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.room.dto.OperatingHoursDtos.*;
import com.bookedmr.backend.room.service.OperatingHoursService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/operating-hours")
@RequiredArgsConstructor
public class AdminOperatingHoursController {

    private final OperatingHoursService hours;

    @GetMapping
    public ResponseEntity<List<HoursResponse>> list(
            @AuthenticationPrincipal Jwt actor
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(hours.globalHours(
                        actorId(actor),
                        sid(actor)
                ));
    }

    @PutMapping("/{dayOfWeek}")
    public ResponseEntity<HoursResponse> update(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Integer dayOfWeek,
            @RequestBody HoursRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(hours.updateGlobal(
                        actorId(actor),
                        sid(actor),
                        dayOfWeek,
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
