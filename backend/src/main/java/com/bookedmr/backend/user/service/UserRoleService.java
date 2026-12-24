package com.bookedmr.backend.user.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;
import com.bookedmr.backend.audit.repository.AuditLogRepository;

import com.bookedmr.backend.auth.repository.UserLoginSecurityRepository;
import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.auth.service.SessionRevocation;

import com.bookedmr.backend.common.AdminActionReason;
import com.bookedmr.backend.common.ApiStatus;

import com.bookedmr.backend.user.dto.UserDtos.PromotionRequest;
import com.bookedmr.backend.user.dto.UserDtos.UserDetail;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;
import com.bookedmr.backend.user.service.UserProfileService.ProfileFailure;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class UserRoleService {

    private final AdminAccess admins;
    private final UserLoginSecurityRepository security;
    private final SessionRevocation revocation;
    private final AuditLogRepository audits;
    private final UserProfileService profiles;
    private final Clock clock;

    public UserDetail promote(
            Long actor,
            UUID sid,
            Long target,
            PromotionRequest request
    ) {

        var user = admins.lock(
                actor, sid, target, "EMPLOYEE_PROMOTED"
        ).orElseThrow(() ->
                new ProfileFailure(ApiStatus.NOT_FOUND));

        if (request == null
                || !Boolean.TRUE.equals(request.confirmed())) {

            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        String reason;

        try {
            reason = AdminActionReason.validate(request.reason());
        } catch (IllegalArgumentException ex) {
            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        // เลื่อนสิทธิ์ได้เฉพาะ Employee ที่ใช้งานปกติ
        if (user.getRole() != UserRole.EMPLOYEE
                || user.getStatus() != UserStatus.ACTIVE) {

            throw new ProfileFailure(ApiStatus.CONFLICT);
        }

        // ต้องมีข้อมูล Login Security และไม่ติด Lock
        var state = security.findLockedByUserId(target)
                .orElseThrow(() ->
                        new ProfileFailure(ApiStatus.CONFLICT));

        if (state.isLocked()) {
            throw new ProfileFailure(ApiStatus.CONFLICT);
        }

        var now = clock.instant()
                .truncatedTo(ChronoUnit.MICROS);

        // เปลี่ยน Role โดยไม่เปลี่ยนข้อมูลบัญชีอื่น
        user.setRole(UserRole.ADMIN);

        // บังคับเข้าสู่ระบบใหม่ทุกอุปกรณ์
        revocation.all(target, "ROLE_PROMOTED", now);

        audits.append(new AuditLog(
                actor,
                AuditModule.M02,
                "EMPLOYEE_PROMOTED",
                "USER",
                target.toString(),
                AuditOutcome.SUCCESS,
                Map.of(
                    "previousRole", "EMPLOYEE",
                    "newRole", "ADMIN",
                    "reason", reason
                ),
                now
        ));

        return profiles.detail(actor, sid, target);
    }
}
