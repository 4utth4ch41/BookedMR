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

import com.bookedmr.backend.auth.repository.AccountActivationTokenRepository;
import com.bookedmr.backend.auth.repository.PasswordResetTokenRepository;
import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.auth.service.SessionRevocation;

import com.bookedmr.backend.booking.service.BookingCancellationService;
import com.bookedmr.backend.common.ApiStatus;

import com.bookedmr.backend.user.dto.UserDtos.StatusUpdate;
import com.bookedmr.backend.user.dto.UserDtos.UserDetail;
import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;

import com.bookedmr.backend.user.service.UserProfileService.ProfileFailure;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class UserStatusService {

    private final AdminAccess admins;
    private final SessionRevocation revocation;
    private final AccountActivationTokenRepository activations;
    private final PasswordResetTokenRepository resets;
    private final BookingCancellationService bookings;
    private final AuditLogRepository audits;
    private final UserProfileService profiles;
    private final Clock clock;

    // เปลี่ยนสถานะบัญชี Employee โดย Admin
    public UserDetail changeStatus(
            Long actor,
            UUID sid,
            Long target,
            StatusUpdate request
    ) {

        User user = admins.lock(
                actor, sid, target, "EMPLOYEE_STATUS_CHANGED"
        ).orElseThrow(() ->
                new ProfileFailure(ApiStatus.NOT_FOUND));

        // ห้ามเปลี่ยนสถานะบัญชี Admin
        if (user.getRole() != UserRole.EMPLOYEE) {
            throw new ProfileFailure(ApiStatus.FORBIDDEN);
        }

        if (request == null
                || request.status() == null
                || !Boolean.TRUE.equals(request.confirmed())) {

            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        String reason = validateReason(request.reason());

        UserStatus previous = user.getStatus();
        UserStatus next = request.status();

        String event = transition(user, next);

        var now = clock.instant()
                .truncatedTo(ChronoUnit.MICROS);

        int cancelledBookings = 0;

        // เพิกถอนสิทธิ์เดิมเมื่อระงับหรือปิดบัญชี
        if (next == UserStatus.SUSPENDED
                || next == UserStatus.INACTIVE) {

            revocation.all(target, event, now);

            activations.findOutstandingByUserId(target)
                    .ifPresent(token -> token.revoke(now));

            resets.findOutstandingByUserId(target)
                    .ifPresent(token -> token.revoke(now));
        }

        // ยกเลิกรายการจองในอนาคตเมื่อปิดบัญชี
        if (next == UserStatus.INACTIVE) {

            cancelledBookings = bookings.cancelFutureBookings(
                    target,
                    actor,
                    reason,
                    now
            );
        }

        // ไม่แก้ไข Username, Password, Role หรือ Login Lock
        user.setStatus(next);
        user.setStatusChangedAt(now);
        user.setStatusChangedBy(actor);

        // บันทึก Audit Log ใน Transaction เดียวกัน
        audits.append(new AuditLog(
                actor,
                AuditModule.M02,
                event,
                "USER",
                target.toString(),
                AuditOutcome.SUCCESS,
                Map.of(
                    "previousStatus", previous.name(),
                    "newStatus", next.name(),
                    "reason", reason,
                    "cancelledBookings", cancelledBookings
                ),
                now
        ));

        return profiles.detail(actor, sid, target);
    }

    // ตรวจสอบ State Transition ที่ได้รับอนุญาต
    private String transition(User user, UserStatus next) {

        UserStatus current = user.getStatus();

        return switch (current) {

            case ACTIVE -> switch (next) {
                case SUSPENDED -> "EMPLOYEE_SUSPENDED";
                case INACTIVE -> "EMPLOYEE_DEACTIVATED";
                default -> throw conflict();
            };

            case SUSPENDED -> switch (next) {
                case ACTIVE -> "EMPLOYEE_RESTORED";
                case INACTIVE -> "EMPLOYEE_DEACTIVATED";
                default -> throw conflict();
            };

            case PENDING_ACTIVATION -> {

                if (next != UserStatus.INACTIVE) {
                    throw conflict();
                }

                yield "PENDING_ACCOUNT_CANCELLED";
            }

            case INACTIVE -> {

                boolean previouslyActivated =
                        user.getActivatedAt() != null;

                boolean hasPassword =
                        user.getPasswordHash() != null
                        && !user.getPasswordHash().isBlank();

                // ป้องกันการคืนสถานะบัญชีที่ข้อมูลไม่สอดคล้องกัน
                if (previouslyActivated != hasPassword) {
                    throw conflict();
                }

                if (previouslyActivated
                        && next == UserStatus.ACTIVE) {

                    yield "EMPLOYEE_REACTIVATED";
                }

                if (!previouslyActivated
                        && next == UserStatus.PENDING_ACTIVATION) {

                    yield "PENDING_ACCOUNT_RESTORED";
                }

                throw conflict();
            }
        };
    }

    private String validateReason(String value) {

        if (value == null) {
            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        String reason = value.strip();

        int length = reason.codePointCount(
                0, reason.length()
        );

        if (reason.isBlank()
                || length < 5
                || length > 500
                || reason.codePoints()
                    .anyMatch(Character::isISOControl)) {

            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        return reason;
    }

    private ProfileFailure conflict() {
        return new ProfileFailure(ApiStatus.CONFLICT);
    }
}
