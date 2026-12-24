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
}
