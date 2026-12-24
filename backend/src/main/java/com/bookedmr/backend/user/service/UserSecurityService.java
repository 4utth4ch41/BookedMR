package com.bookedmr.backend.user.service;

import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;
import com.bookedmr.backend.audit.repository.AuditLogRepository;

import com.bookedmr.backend.auth.repository.UserLoginSecurityRepository;
import com.bookedmr.backend.auth.service.AdminAccess;

import com.bookedmr.backend.common.ApiStatus;
import com.bookedmr.backend.user.dto.UserDtos.*;
import com.bookedmr.backend.user.service.UserProfileService.ProfileFailure;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class UserSecurityService {

    private final AdminAccess admins;
    private final AuditLogRepository audits;
    private final UserLoginSecurityRepository security;

    private static final Set<Integer> ALLOWED_SIZES =
            Set.of(10, 25, 50, 100);

    // อนุญาตให้อ่าน Reason เฉพาะ Event ที่กำหนดไว้
    private static final Set<String> REASON_EVENTS = Set.of(
            "EMPLOYEE_EMAIL_CHANGED",
            "EMPLOYEE_SUSPENDED",
            "EMPLOYEE_RESTORED",
            "EMPLOYEE_DEACTIVATED",
            "EMPLOYEE_REACTIVATED",
            "PENDING_ACCOUNT_CANCELLED",
            "PENDING_ACCOUNT_RESTORED",
            "EMPLOYEE_PROMOTED",
            "ADMIN_UNLOCK",
            "ADMIN_INVITATION"
    );

    // ใช้ภายใน Package หลังตรวจสอบสิทธิ์บัญชีแล้วเท่านั้น
    SecurityDetail detail(Long userId) {

        var state = security.findByUserId(userId)
                .orElse(null);

        var lastLogin = audits.findLastSuccessfulLogin(
                userId.toString()
        ).orElse(null);

        return new SecurityDetail(
                state == null ? null : state.getFailedAttempts(),
                lastLogin,
                state == null ? null : state.getLastFailedAt(),
                state == null ? null : state.getLockedAt(),
                state == null ? null : state.getLastUnlockedAt(),
                state == null ? null : state.getLastUnlockedBy()
        );
    }

    // Admin อ่านประวัติของบัญชีเป้าหมาย
    public SecurityHistoryPage history(
            Long actor,
            UUID sid,
            Long target,
            String eventType,
            Integer page,
            Integer size
    ) {

        admins.lock(actor, sid, target, "USER_SECURITY_HISTORY")
                .orElseThrow(() ->
                        new ProfileFailure(ApiStatus.NOT_FOUND));

        int currentPage = page == null ? 0 : page;
        int pageSize = size == null ? 10 : size;

        if (currentPage < 0
                || !ALLOWED_SIZES.contains(pageSize)
                || (long) currentPage * pageSize > Integer.MAX_VALUE) {

            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        String event = eventType == null
                ? null : eventType.strip();

        if (event != null && event.isEmpty()) {
            event = null;
        }

        if (event != null
                && !event.matches("[A-Z0-9_]{1,80}")) {

            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        var result = audits.findUserHistory(
                target.toString(),
                event,
                PageRequest.of(currentPage, pageSize)
        );

        return new SecurityHistoryPage(
                result.getContent().stream()
                        .map(this::toItem)
                        .toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    private SecurityHistoryItem toItem(AuditLog entry) {

        String reason = null;

        // ไม่เปิดเผย Raw Audit Metadata
        if (entry.getModule() == AuditModule.M02
                && entry.getOutcome() == AuditOutcome.SUCCESS
                && REASON_EVENTS.contains(entry.getEventType())) {

            var metadata = entry.getMetadata();

            if (metadata != null
                    && metadata.get("reason") instanceof String value
                    && value.codePointCount(0, value.length()) <= 500
                    && value.codePoints()
                        .noneMatch(Character::isISOControl)) {

                reason = value;
            }
        }

        return new SecurityHistoryItem(
                entry.getId(),
                entry.getActorUserId(),
                entry.getModule().name(),
                entry.getEventType(),
                entry.getOutcome().name(),
                reason,
                entry.getCreatedAt()
        );
    }
}
