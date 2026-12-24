package com.bookedmr.backend.user.service;

import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.user.dto.UserDtos.UserPage;
import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;
import com.bookedmr.backend.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserQueryService {

    // ค่าเริ่มต้นสำหรับ Pagination
    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 10;

    // จำนวนรายการต่อหน้าที่อนุญาต
    private static final Set<Integer> ALLOWED_SIZES =
            Set.of(10, 25, 50, 100);

    // ค่าเริ่มต้นสำหรับ Sorting
    private static final String DEFAULT_SORT =
            "createdAt,desc";

    private final UserRepository users;

    // ค้นหา กรอง เรียงลำดับ และแบ่งหน้า
    public UserPage search(
            String keyword,
            UserRole role,
            UserStatus status,
            Boolean locked,
            Integer page,
            Integer size,
            String sort
    ) {

        int pageNumber = page == null
                ? DEFAULT_PAGE : page;

        int pageSize = size == null
                ? DEFAULT_SIZE : size;

        validatePagination(pageNumber, pageSize);

        Sort sorting = resolveSort(sort);

        String pattern = resolvePattern(keyword);

        var pageable = PageRequest.of(
                pageNumber,
                pageSize,
                sorting
        );

        var result = users.searchUsers(
                pattern,
                role,
                status,
                locked,
                pageable
        );

        return new UserPage(
                result.getContent(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    // ตรวจสอบ Page และ Page Size
    private void validatePagination(
            int page,
            int size
    ) {

        if (page < 0) {
            throw new InvalidQueryException(
                    "Invalid page number"
            );
        }

        if (!ALLOWED_SIZES.contains(size)) {
            throw new InvalidQueryException(
                    "Invalid page size"
            );
        }

        // ป้องกัน Offset เกินขอบเขตของ JPA
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new InvalidQueryException(
                    "Page offset exceeds supported range"
            );
        }
    }

    // ตรวจสอบ Field และ Direction ที่อนุญาต
    private Sort resolveSort(String requestedSort) {

        String value = requestedSort == null
                ? DEFAULT_SORT : requestedSort;

        String[] parts = value.split(",", -1);

        if (parts.length != 2) {
            throw new InvalidQueryException(
                    "Invalid sort format"
            );
        }

        String field = parts[0].strip();

        Sort.Direction direction = switch (
                parts[1].strip()
        ) {
            case "asc" -> Sort.Direction.ASC;
            case "desc" -> Sort.Direction.DESC;
            default -> throw new InvalidQueryException(
                    "Invalid sort direction"
            );
        };

        Sort sorting = switch (field) {

            case "name" -> Sort.by(
                    direction,
                    "firstName",
                    "lastName"
            );

            case "username" -> Sort.by(
                    direction,
                    "username"
            );

            case "createdAt" -> Sort.by(
                    direction,
                    "createdAt"
            );

            default -> throw new InvalidQueryException(
                    "Invalid sort field"
            );
        };

        // ทำให้ลำดับคงที่เมื่อข้อมูลหลักซ้ำกัน
        return sorting.and(
                Sort.by(direction, "id")
        );
    }

    // เตรียม Keyword สำหรับ LIKE Query
    private String resolvePattern(String keyword) {

        if (keyword == null || keyword.isBlank()) {
            return "%";
        }

        String value = keyword.strip();

        // Escape Wildcard เพื่อค้นหาตัวอักษรจริง
        value = value
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");

        return "%" + value + "%";
    }

    // Exception สำหรับเงื่อนไขค้นหาที่ไม่ถูกต้อง
    public static final class InvalidQueryException
            extends RuntimeException {

        public InvalidQueryException(String message) {
            super(message);
        }
    }
}
