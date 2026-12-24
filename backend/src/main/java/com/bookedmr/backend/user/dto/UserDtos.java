package com.bookedmr.backend.user.dto;

import java.time.Instant;
import java.util.List;

import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;

public final class UserDtos {

    private UserDtos() {}

    // ข้อมูลผู้ใช้งานสำหรับหน้ารายการ
    public record UserSummary(
            Long id,
            String username,
            String firstName,
            String lastName,
            String email,
            UserRole role,
            UserStatus status,
            Boolean locked,
            Instant createdAt
    ) {}

    // ข้อมูลผลลัพธ์แบบแบ่งหน้า
    public record UserPage(
            List<UserSummary> content,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}

    // ข้อมูลโปรไฟล์ทั่วไป
    public record UserProfile(
            Long id,
            String username,
            String firstName,
            String lastName,
            String email,
            UserRole role,
            UserStatus status,
            Instant createdAt
    ) {}

    // รายละเอียดสำหรับ Admin
    public record UserDetail(
            UserProfile profile,
            Boolean locked,
            Instant activatedAt,
            Instant passwordChangedAt,
            Instant statusChangedAt,
            SecurityDetail security
    ) {}

    // อนุญาตให้แก้ไขเฉพาะชื่อและนามสกุล
    public record ProfileUpdate(
            String firstName,
            String lastName
    ) {
        @Override
        public String toString() {
            return "ProfileUpdate[redacted]";
        }
    }

    // การเปลี่ยนอีเมลต้องมีเหตุผลและการยืนยัน
    public record EmailUpdate(
            String email,
            String reason,
            Boolean confirmed
    ) {
        @Override
        public String toString() {
            return "EmailUpdate[redacted]";
        }
    }


    // การเปลี่ยนสถานะบัญชีต้องมีเหตุผลและการยืนยัน
    public record StatusUpdate(
            UserStatus status,
            String reason,
            Boolean confirmed
    ) {
        @Override
        public String toString() {
            return "StatusUpdate[redacted]";
        }
    }


    // คำขอเลื่อนสิทธิ์ Employee เป็น Admin
    public record PromotionRequest(
            String reason,
            Boolean confirmed
    ) {
        @Override
        public String toString() {
            return "PromotionRequest[redacted]";
        }
    }


    // ข้อมูลความปลอดภัยสำหรับ Admin เท่านั้น
    public record SecurityDetail(
            Integer failedAttempts,
            Instant lastSuccessfulLoginAt,
            Instant lastFailedAt,
            Instant lockedAt,
            Instant lastUnlockedAt,
            Long lastUnlockedBy
    ) {}

    // ข้อมูลประวัติกิจกรรมที่ผ่านการคัดกรองแล้ว
    public record SecurityHistoryItem(
            Long id,
            Long actorUserId,
            String module,
            String eventType,
            String outcome,
            String reason,
            Instant createdAt
    ) {}

    // ผลลัพธ์ประวัติกิจกรรมแบบแบ่งหน้า
    public record SecurityHistoryPage(
            List<SecurityHistoryItem> content,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}

}
