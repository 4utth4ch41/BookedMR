package com.bookedmr.backend.user.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.bookedmr.backend.user.enums.UserRole;
import com.bookedmr.backend.user.enums.UserStatus;
import com.bookedmr.backend.user.repository.UserRepository;
import com.bookedmr.backend.user.service.UserQueryService.InvalidQueryException;

class UserQueryServiceTest {

    private UserRepository users;
    private UserQueryService service;

    @BeforeEach
    void setup() {
        users = mock(UserRepository.class);
        service = new UserQueryService(users);

        when(users.searchUsers(
                anyString(),
                nullable(UserRole.class),
                nullable(UserStatus.class),
                nullable(Boolean.class),
                any(Pageable.class)
        )).thenAnswer(invocation ->
                Page.empty(invocation.getArgument(4)));
    }

    // ตรวจสอบค่าเริ่มต้น
    @Test
    void defaultPaginationAndSorting() {

        var result = service.search(
                null, null, null, null,
                null, null, null
        );

        assertEquals(0, result.page());
        assertEquals(10, result.size());
        assertEquals(0, result.totalElements());

        verify(users).searchUsers(
                eq("%"),
                isNull(),
                isNull(),
                isNull(),
                argThat(p ->
                        p.getPageNumber() == 0
                        && p.getPageSize() == 10
                        && p.getSort().equals(
                            Sort.by(
                                Sort.Direction.DESC,
                                "createdAt", "id"
                            )
                        )
                )
        );
    }

    // ตรวจสอบ Page Size ที่อนุญาต
    @ParameterizedTest
    @ValueSource(ints = {10, 25, 50, 100})
    void allowedPageSizes(int size) {

        var result = service.search(
                null, null, null, null,
                0, size, null
        );

        assertEquals(size, result.size());
    }

    // ปฏิเสธ Page Size ที่ไม่ถูกต้อง
    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 1, 11, 101, 1000})
    void rejectsInvalidPageSize(int size) {

        assertThrows(
                InvalidQueryException.class,
                () -> service.search(
                    null, null, null, null,
                    0, size, null
                )
        );

        verifyNoInteractions(users);
    }

    // ปฏิเสธ Page ติดลบ
    @Test
    void rejectsNegativePage() {

        assertThrows(
                InvalidQueryException.class,
                () -> service.search(
                    null, null, null, null,
                    -1, 10, null
                )
        );

        verifyNoInteractions(users);
    }

    // ป้องกัน Offset เกินขอบเขต
    @Test
    void rejectsOffsetOverflow() {

        assertThrows(
                InvalidQueryException.class,
                () -> service.search(
                    null, null, null, null,
                    Integer.MAX_VALUE, 100, null
                )
        );

        verifyNoInteractions(users);
    }

    // ตรวจสอบการส่ง Filter พร้อมกัน
    @Test
    void forwardsCombinedFilters() {

        service.search(
                "  Somchai  ",
                UserRole.EMPLOYEE,
                UserStatus.ACTIVE,
                true,
                2,
                25,
                "username,asc"
        );

        verify(users).searchUsers(
                eq("%Somchai%"),
                eq(UserRole.EMPLOYEE),
                eq(UserStatus.ACTIVE),
                eq(true),
                argThat(p ->
                        p.getPageNumber() == 2
                        && p.getPageSize() == 25
                        && p.getSort().equals(
                            Sort.by(
                                Sort.Direction.ASC,
                                "username", "id"
                            )
                        )
                )
        );
    }

    // ตรวจสอบการ Escape Wildcard
    @Test
    void escapesWildcardCharacters() {

        service.search(
                "user_100%!",
                null, null, null,
                0, 10, null
        );

        verify(users).searchUsers(
                eq("%user!_100!%!!%"),
                isNull(),
                isNull(),
                isNull(),
                any(Pageable.class)
        );
    }

    // ค้นหาด้วยค่าว่าง
    @Test
    void blankKeywordDoesNotFilter() {

        service.search(
                "   ",
                null, null, null,
                0, 10, null
        );

        verify(users).searchUsers(
                eq("%"),
                isNull(),
                isNull(),
                isNull(),
                any(Pageable.class)
        );
    }

    // เรียงตามชื่อ นามสกุล และ ID
    @Test
    void sortsByFullName() {

        service.search(
                null, null, null, null,
                0, 10, "name,asc"
        );

        verify(users).searchUsers(
                eq("%"),
                isNull(),
                isNull(),
                isNull(),
                argThat(p -> p.getSort().equals(
                        Sort.by(
                            Sort.Direction.ASC,
                            "firstName",
                            "lastName",
                            "id"
                        )
                ))
        );
    }

    // ปฏิเสธ Sort ที่ไม่อยู่ใน Allowlist
    @ParameterizedTest
    @ValueSource(strings = {
        "passwordHash,asc",
        "email,desc",
        "createdAt,invalid",
        "username",
        "name,asc,extra",
        ""
    })
    void rejectsInvalidSort(String sort) {

        assertThrows(
                InvalidQueryException.class,
                () -> service.search(
                    null, null, null, null,
                    0, 10, sort
                )
        );

        verifyNoInteractions(users);
    }
}
