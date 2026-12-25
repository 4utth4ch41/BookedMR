package com.bookedmr.backend.room.controller;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.room.service.RoomImageService;
import com.bookedmr.backend.room.service.RoomImageService.ImageResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/rooms/{id}/image")
@RequiredArgsConstructor
public class AdminRoomImageController {

    private final RoomImageService images;

    @GetMapping
    public ResponseEntity<byte[]> read(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id
    ) {
        return imageResponse(images.adminRead(
                actorId(actor), sid(actor), id));
    }

    @PutMapping
    public ResponseEntity<ImageResponse> upload(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            HttpServletRequest request
    ) throws IOException {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(images.upload(
                        actorId(actor),
                        sid(actor),
                        id,
                        request.getInputStream(),
                        request.getContentType()
                ));
    }

    @DeleteMapping
    public ResponseEntity<ImageResponse> remove(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(images.remove(actorId(actor), sid(actor), id));
    }

    static ResponseEntity<byte[]> imageResponse(byte[] image) {

        if (image == null) {
            return ResponseEntity.noContent()
                    .cacheControl(CacheControl.noStore())
                    .build();
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.IMAGE_JPEG)
                .header("X-Content-Type-Options", "nosniff")
                .body(image);
    }

    private Long actorId(Jwt actor) {
        return Long.valueOf(actor.getSubject());
    }

    private UUID sid(Jwt actor) {
        return UUID.fromString(actor.getClaimAsString("sid"));
    }
}
