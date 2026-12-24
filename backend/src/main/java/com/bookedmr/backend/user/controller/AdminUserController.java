package com.bookedmr.backend.user.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bookedmr.backend.user.dto.UserDtos.UserPage;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;
import com.bookedmr.backend.user.service.UserQueryService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserQueryService userQueryService;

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
}
