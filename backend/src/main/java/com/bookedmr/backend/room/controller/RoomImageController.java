package com.bookedmr.backend.room.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.room.service.RoomImageService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/rooms/{id}/image")
@RequiredArgsConstructor
public class RoomImageController {

    private final RoomImageService images;

    @GetMapping
    public ResponseEntity<byte[]> read(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id
    ) {
        return AdminRoomImageController.imageResponse(
                images.read(
                        Long.valueOf(actor.getSubject()),
                        UUID.fromString(actor.getClaimAsString("sid")),
                        id
                ));
    }
}
