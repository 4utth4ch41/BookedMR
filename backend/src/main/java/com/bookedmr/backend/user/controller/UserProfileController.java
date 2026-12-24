package com.bookedmr.backend.user.controller;

import java.util.UUID;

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
