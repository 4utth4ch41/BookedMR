package com.bookedmr.backend.auth.controller;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import com.bookedmr.backend.auth.dto.AuthDtos.*;
import com.bookedmr.backend.auth.service.InvitationService;
import com.bookedmr.backend.auth.service.SessionService;
import com.bookedmr.backend.auth.service.PasswordService;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private static final String COOKIE = "__Host-bookedmr-refresh";
    private final SessionService sessions;
    private final InvitationService invitations;
    private final PasswordService passwords;
    private final Clock clock;

    @GetMapping("/csrf")
    Csrf csrf(CsrfToken csrf) {
        return new Csrf(csrf.getToken());
    }

    @PostMapping("/admin/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    UserId invite(@AuthenticationPrincipal Jwt actor, @RequestBody Invitation request) {
        return new UserId(invitations.invite(Long.valueOf(actor.getSubject()), sessionId(actor),
                request.username(), request.email(),
                request.firstName(), request.lastName(),
                request.role(), request.reason()));
    }

    @PostMapping("/admin/invitations/{id}/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resend(@AuthenticationPrincipal Jwt actor, @PathVariable Long id) {
        invitations.resend(Long.valueOf(actor.getSubject()), sessionId(actor), id);
    }

    @PostMapping("/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void activate(@RequestBody TokenPassword request) {
        invitations.activate(request.token(), request.password());
    }

    @PostMapping("/login")
    Access login(@RequestBody Login request, HttpServletResponse response) {
        return grant(sessions.login(request.username(), request.password()), response);
    }

    @PostMapping("/refresh")
    Access refresh(@CookieValue(name = COOKIE, required = false) String raw, HttpServletResponse response) {
        return grant(sessions.rotate(raw), response);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Jwt actor, HttpServletResponse response) {
        sessions.logout(Long.valueOf(actor.getSubject()), sessionId(actor));
        cookie(response, "", Duration.ZERO);
    }

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgot(@RequestBody Forgot request) {
        passwords.forgot(request.email());
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@RequestBody TokenPassword request) {
        // ยกเลิก Session ของเจ้าของ Reset Token ผ่าน PasswordService
        // ไม่ลบ Refresh Cookie เพราะ Browser อาจ Login ด้วยบัญชีอื่น
        passwords.reset(request.token(), request.password());
    }

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@AuthenticationPrincipal Jwt actor, @RequestBody Change request, HttpServletResponse response) {
        passwords.change(Long.valueOf(actor.getSubject()), sessionId(actor),
                request.currentPassword(), request.password());
        cookie(response, "", Duration.ZERO);
    }

    @PostMapping("/admin/users/{id}/unlock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlock(@AuthenticationPrincipal Jwt actor,
            @PathVariable Long id, @RequestBody Unlock request) {
        passwords.unlock(Long.valueOf(actor.getSubject()),
                sessionId(actor), id, request.reason());
    }

    private static UUID sessionId(Jwt actor) {
        return UUID.fromString(actor.getClaimAsString("sid"));
    }

    private Access grant(SessionService.Grant grant, HttpServletResponse response) {
        cookie(response, grant.refresh(), Duration.between(clock.instant(), grant.deadline()));
        return new Access(grant.access().getTokenValue(), grant.access().getExpiresAt(), grant.deadline(),
                Long.parseLong(grant.access().getSubject()), grant.role());
    }

    private void cookie(HttpServletResponse response, String value, Duration ttl) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, value)
                .path("/").secure(true).httpOnly(true).sameSite("Strict").maxAge(ttl).build().toString());
    }
}
