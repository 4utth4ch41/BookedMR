package com.bookedmr.backend.user.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bookedmr.backend.user.dto.UserDtos.UserPage;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;
import com.bookedmr.backend.user.service.UserQueryService;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.bookedmr.backend.user.dto.UserDtos.*;
import com.bookedmr.backend.user.service.UserProfileService;
import com.bookedmr.backend.user.service.UserStatusService;
import com.bookedmr.backend.user.service.UserRoleService;
import com.bookedmr.backend.user.service.UserSecurityService;
import org.springframework.web.bind.annotation.PostMapping;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserQueryService userQueryService;
    private final UserProfileService profiles;
    private final UserStatusService statuses;
    private final UserRoleService roles;
    private final UserSecurityService userSecurity;

    // ดึงรายชื่อผู้ใช้งาน พร้อมค้นหา กรอง และแบ่งหน้า
    @GetMapping
    public UserPage getUsers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) UserRole role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) Boolean locked,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort
    ) {

        return userQueryService.search(
                keyword,
                role,
                status,
                locked,
                page,
                size,
                sort
        );
    }

    @GetMapping("/{id}")
    public UserDetail detail(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id
    ) {
        return profiles.detail(actorId(actor), sid(actor), id);
    }

    @PatchMapping("/{id}/profile")
    public UserDetail updateProfile(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody ProfileUpdate request
    ) {
        return profiles.updateEmployee(
                actorId(actor), sid(actor), id, request);
    }

    @PatchMapping("/{id}/email")
    public UserDetail changeEmail(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody EmailUpdate request
    ) {
        return profiles.changeEmail(
                actorId(actor), sid(actor), id, request);
    }


    // เปลี่ยนสถานะบัญชี Employee
    @PatchMapping("/{id}/status")
    public UserDetail changeStatus(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody StatusUpdate request
    ) {
        return statuses.changeStatus(
                actorId(actor), sid(actor), id, request);
    }


    // เลื่อนสิทธิ์ Employee เป็น Admin
    @PostMapping("/{id}/promote")
    public UserDetail promote(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestBody PromotionRequest request
    ) {
        return roles.promote(
                actorId(actor), sid(actor), id, request);
    }


    // ประวัติความปลอดภัยและกิจกรรมของบัญชี
    @GetMapping("/{id}/security-history")
    public SecurityHistoryPage securityHistory(
            @AuthenticationPrincipal Jwt actor,
            @PathVariable Long id,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        return userSecurity.history(
                actorId(actor), sid(actor), id,
                eventType, page, size);
    }

    private Long actorId(Jwt actor) {
        return Long.valueOf(actor.getSubject());
    }

    private UUID sid(Jwt actor) {
        return UUID.fromString(actor.getClaimAsString("sid"));
    }

}
