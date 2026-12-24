package com.bookedmr.backend.auth.service;

import static com.bookedmr.backend.auth.service.AuthFailure.Code.*;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Map;
import com.bookedmr.backend.common.AdminActionReason;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.security.PasswordValidator;
import com.bookedmr.backend.auth.security.SecureTokenGenerator;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class AuthSupport {
    private final AuditLogRepository audits;
    private final Clock clock;
    private final PasswordValidator passwords;
    final PasswordEncoder encoder;
    final SecureTokenGenerator tokens;

    Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    void audit(Long actor, String event, Long userId, AuditOutcome outcome) {
        audits.append(new AuditLog(actor, AuditModule.M01, event,
                userId == null ? null : "USER", userId == null ? null : userId.toString(),
                outcome, null, now()));
    }

    // ตรวจสอบเหตุผลก่อนดำเนินการที่มีความเสี่ยง
    String requireReason(Long actor, String event,
            Long userId, String value) {
        try {
            return AdminActionReason.validate(value);
        } catch (IllegalArgumentException invalid) {
            throw deny(actor, event, userId, INVALID_INPUT);
        }
    }

    // Audit สำหรับงานจัดการผู้ใช้งาน M02
    void auditManagement(Long actor, String event,
            Long userId, String reason) {

        audits.append(new AuditLog(
                actor, AuditModule.M02, event,
                "USER", userId.toString(),
                AuditOutcome.SUCCESS,
                Map.of("reason", reason), now()));
    }

    AuthFailure deny(Long actor, String event, Long userId, AuthFailure.Code code) {
        audit(actor, event, userId, AuditOutcome.DENIED);
        return new AuthFailure(code);
    }

    String encode(String candidate, String event, Long id) {
        try {
            passwords.validate(candidate);
        } catch (IllegalArgumentException rejected) {
            throw deny(null, event, id, PASSWORD_REJECTED);
        } catch (IllegalStateException unavailable) {
            throw deny(null, event, id, UNAVAILABLE);
        }
        return encoder.encode(candidate);
    }

    String hash(String token, String event) {
        try {
            return tokens.hash(token);
        } catch (IllegalArgumentException invalid) {
            throw deny(null, event, null, INVALID_TOKEN);
        }
    }

    static boolean limited(Optional<Instant> latest, long count, Instant now) {
        return count >= 5 || latest.filter(t -> now.isBefore(t.plusSeconds(60))).isPresent();
    }
}
