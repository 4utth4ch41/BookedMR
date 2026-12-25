package com.bookedmr.backend.user.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.audit.entity.AuditLog;
import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;
import com.bookedmr.backend.audit.repository.AuditLogRepository;
import com.bookedmr.backend.auth.bootstrap.EmailPolicy;
import com.bookedmr.backend.auth.repository.*;
import com.bookedmr.backend.auth.service.AdminAccess;
import com.bookedmr.backend.auth.service.SessionRevocation;
import com.bookedmr.backend.common.ApiStatus;
import com.bookedmr.backend.user.dto.UserDtos.*;
import com.bookedmr.backend.user.entity.User;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class UserProfileService {

    private final AvatarStorage avatars;
    private final UserRepository users;
    private final UserLoginSecurityRepository security;
    private final AuthSessionRepository sessions;
    private final AccountActivationTokenRepository activations;
    private final PasswordResetTokenRepository resets;
    private final SessionRevocation revocation;
    private final AdminAccess admins;
    private final AuditLogRepository audits;
    private final Clock clock;
    private final UserSecurityService userSecurity;

    @Value("${bookedmr.security.email.allowed-domains:}")
    private String domains;

    // ดูรายละเอียดผู้ใช้งานโดย Admin
    public UserDetail detail(Long actor, UUID sid, Long target) {
        return toDetail(adminTarget(actor, sid, target, "USER_DETAIL"));
    }

    // ดูโปรไฟล์ของบัญชีที่เข้าสู่ระบบ
    public UserProfile me(Long actor, UUID sid) {
        return toProfile(self(actor, sid));
    }

    public record Avatar(String initials, byte[] png) {}

    public Avatar avatar(Long actor, UUID sid) {
        User user = self(actor, sid);
        return avatarResponse(user, avatars.read(user.getAvatarRef()));
    }

    public Avatar updateAvatar(Long actor, UUID sid, byte[] image) {
        User user = self(actor, sid);
        user.setAvatarRef(avatars.replace(user.getAvatarRef(), image));
        audit(actor, actor, image == null ? "AVATAR_REMOVED" : "AVATAR_UPDATED", null);
        return avatarResponse(user, image);
    }

    private Avatar avatarResponse(User user, byte[] image) {
        String initials = Character.toString(user.getFirstName().codePointAt(0))
                + Character.toString(user.getLastName().codePointAt(0));
        return new Avatar(initials, image);
    }

    // แก้ไขชื่อและนามสกุลของตนเอง
    public UserProfile updateMe(
            Long actor, UUID sid, ProfileUpdate request
    ) {
        User user = self(actor, sid);
        updateNames(user, request);
        audit(actor, user.getId(), "SELF_PROFILE_UPDATED", null);
        return toProfile(user);
    }

    // Admin แก้ไขชื่อและนามสกุล Employee
    public UserDetail updateEmployee(
            Long actor, UUID sid, Long target,
            ProfileUpdate request
    ) {
        User user = adminTarget(
                actor, sid, target, "EMPLOYEE_PROFILE_UPDATED"
        );

        requireEmployee(user);
        updateNames(user, request);

        audit(actor, target, "EMPLOYEE_PROFILE_UPDATED", null);

        return toDetail(user);
    }

    // เปลี่ยนอีเมลพร้อมเพิกถอนสิทธิ์เดิมใน Transaction เดียว
    public UserDetail changeEmail(
            Long actor, UUID sid, Long target,
            EmailUpdate request
    ) {
        User user = adminTarget(
                actor, sid, target, "EMPLOYEE_EMAIL_CHANGED"
        );

        requireEmployee(user);

        if (request == null
                || !Boolean.TRUE.equals(request.confirmed())) {
            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        String reason = validateText(request.reason(), 5, 500);

        EmailPolicy policy;

        try {
            policy = new EmailPolicy(domains);
        } catch (IllegalArgumentException ex) {
            throw new ProfileFailure(ApiStatus.UNAVAILABLE);
        }

        String email;

        try {
            email = policy.validate(request.email());
        } catch (IllegalArgumentException ex) {
            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        if (user.getEmail().equalsIgnoreCase(email)
                || users.existsByEmailIgnoreCase(email)) {
            throw new ProfileFailure(ApiStatus.CONFLICT);
        }

        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);

        user.setEmail(email);

        // เพิกถอน Activation Token และ Reset Token ที่ยังไม่ได้ใช้
        activations.findOutstandingByUserId(target)
                .ifPresent(token -> token.revoke(now));

        resets.findOutstandingByUserId(target)
                .ifPresent(token -> token.revoke(now));

        // เพิกถอน Session และ Refresh Token ทุกอุปกรณ์
        revocation.all(target, "EMAIL_CHANGED", now);

        // ไม่บันทึกอีเมลเดิมหรืออีเมลใหม่ลง Audit Metadata
        audit(actor, target, "EMPLOYEE_EMAIL_CHANGED",
                Map.of("reason", reason));

        return toDetail(user);
    }

    // ตรวจสอบสิทธิ์หลัง Lock บัญชีตามลำดับ ID
    private User adminTarget(
            Long actor, UUID sid, Long target, String event
    ) {
        return admins.lock(actor, sid, target, event)
                .orElseThrow(() ->
                        new ProfileFailure(ApiStatus.NOT_FOUND));
    }

    // ตรวจสอบ Session อีกครั้งหลัง Lock บัญชีตนเอง
    private User self(Long actor, UUID sid) {

        User user = users.findLockedById(actor)
                .orElseThrow(() ->
                        new ProfileFailure(ApiStatus.UNAUTHORIZED));

        var now = clock.instant();

        if (sessions.liveRole(sid, actor, now, now).isEmpty()) {
            throw new ProfileFailure(ApiStatus.UNAUTHORIZED);
        }

        return user;
    }

    private void requireEmployee(User user) {
        if (user.getRole() != UserRole.EMPLOYEE) {
            throw new ProfileFailure(ApiStatus.FORBIDDEN);
        }
    }

    private void updateNames(User user, ProfileUpdate request) {

        if (request == null) {
            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        String firstName = validateText(request.firstName(), 1, 100);
        String lastName = validateText(request.lastName(), 1, 100);

        user.setFirstName(firstName);
        user.setLastName(lastName);
    }

    // ตรวจสอบความยาวด้วย Unicode Code Points
    private String validateText(String value, int min, int max) {

        if (value == null) {
            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        String normalized = value.strip();

        int length = normalized.codePointCount(
                0, normalized.length()
        );

        if (normalized.isBlank()
                || length < min
                || length > max
                || normalized.codePoints().anyMatch(Character::isISOControl)) {
            throw new ProfileFailure(ApiStatus.INVALID_INPUT);
        }

        return normalized;
    }

    private UserProfile toProfile(User user) {
        return new UserProfile(
                user.getId(),
                user.getUsername(),
                user.getFirstName(),
                user.getLastName(),
                user.getEmail(),
                user.getRole(),
                user.getStatus(),
                user.getCreatedAt()
        );
    }

    private UserDetail toDetail(User user) {

        Boolean locked = security.findByUserId(user.getId())
                .map(state -> state.isLocked())
                .orElse(null);

        return new UserDetail(
                toProfile(user),
                locked,
                user.getActivatedAt(),
                user.getPasswordChangedAt(),
                user.getStatusChangedAt(),
                userSecurity.detail(user.getId())
        );
    }

    private void audit(
            Long actor, Long target, String event,
            Map<String, Object> metadata
    ) {
        audits.append(new AuditLog(
                actor,
                AuditModule.M02,
                event,
                "USER",
                target.toString(),
                AuditOutcome.SUCCESS,
                metadata,
                clock.instant()
        ));
    }

    public static final class ProfileFailure
            extends RuntimeException {

        public final ApiStatus status;

        public ProfileFailure(ApiStatus status) {
            super(status.getErrorCode());
            this.status = status;
        }
    }
}
