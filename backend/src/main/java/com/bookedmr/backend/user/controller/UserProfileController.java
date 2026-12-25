package com.bookedmr.backend.user.controller;

import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import com.bookedmr.backend.user.service.AvatarStorage;
import com.bookedmr.backend.user.service.UserProfileService.Avatar;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.user.dto.UserDtos.*;
import com.bookedmr.backend.user.service.UserProfileService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class UserProfileController {

    private final UserProfileService profiles;
    private final AvatarStorage avatars;

    @GetMapping("/avatar")
    public ResponseEntity<Avatar> avatar(@AuthenticationPrincipal Jwt actor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(profiles.avatar(actorId(actor), sid(actor)));
    }

    @PutMapping("/avatar")
    public ResponseEntity<Avatar> upload(@AuthenticationPrincipal Jwt actor, HttpServletRequest request)
            throws java.io.IOException {
        byte[] png = avatars.normalize(request.getInputStream(), request.getContentType());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(profiles.updateAvatar(actorId(actor), sid(actor), png));
    }

    @DeleteMapping("/avatar")
    public ResponseEntity<Avatar> remove(@AuthenticationPrincipal Jwt actor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(profiles.updateAvatar(actorId(actor), sid(actor), null));
    }

    @GetMapping
    public UserProfile me(@AuthenticationPrincipal Jwt actor) {
        return profiles.me(actorId(actor), sid(actor));
    }

    @PatchMapping
    public UserProfile update(
            @AuthenticationPrincipal Jwt actor,
            @RequestBody ProfileUpdate request
    ) {
        return profiles.updateMe(
                actorId(actor), sid(actor), request);
    }

    private Long actorId(Jwt actor) {
        return Long.valueOf(actor.getSubject());
    }

    private UUID sid(Jwt actor) {
        return UUID.fromString(actor.getClaimAsString("sid"));
    }
}
