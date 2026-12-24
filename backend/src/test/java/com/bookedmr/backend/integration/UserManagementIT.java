package com.bookedmr.backend.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.security.AccessTokens;

import jakarta.persistence.EntityManager;
import tools.jackson.databind.json.JsonMapper;

@GuardedApplicationTest
@Transactional
class UserManagementIT {

    private static final String BASE = "/api/admin/users";

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired AuthSessionRepository sessions;
    @Autowired AccessTokens access;

    private final JsonMapper json = new JsonMapper();

    private MockMvc mvc;
    private String adminToken;
    private String prefix;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {

        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);

        registry.add(
                "bookedmr.security.jwt.key",
                () -> Base64.getEncoder().encodeToString(key)
        );

        registry.add(
                "bookedmr.security.email.allowed-domains",
                () -> "example.org"
        );
    }

    @BeforeEach
    void setup() {

        mvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        prefix = "usr03-" + UUID.randomUUID()
                .toString().substring(0, 8);

        Long adminId = jdbc.queryForObject("""
                select id from public.users
                where role = 'ADMIN'
                and status = 'ACTIVE'
                order by id
                limit 1
                """, Long.class);

        adminToken = issueToken(adminId);
    }

    private String issueToken(Long userId) {

        var session = sessions.save(
                new AuthSession(userId, Instant.now())
        );

        em.flush();

        return access.issue(session).getTokenValue();
    }

    // สร้างข้อมูลจำลองเฉพาะ Test Transaction
    private Long fixture(
            String suffix,
            String firstName,
            String lastName,
            String status,
            boolean locked
    ) {

        String username = prefix + suffix;

        String hash = jdbc.queryForObject("""
                select password_hash from public.users
                where role = 'ADMIN'
                and status = 'ACTIVE'
                order by id
                limit 1
                """, String.class);

        boolean activated =
                status.equals("ACTIVE")
                || status.equals("SUSPENDED");

        Long id = jdbc.queryForObject("""
                insert into public.users (
                    username, email,
                    first_name, last_name,
                    role, status,
                    password_hash, activated_at
                )
                values (
                    ?, ?, ?, ?,
                    'EMPLOYEE', ?,
                    ?,
                    case when ? then now() else null end
                )
                returning id
                """,
                Long.class,
                username,
                username + "@example.org",
                firstName,
                lastName,
                status,
                activated ? hash : null,
                activated
        );

        jdbc.update("""
                insert into public.user_login_security (
                    user_id,
                    failed_attempts,
                    locked_at
                )
                values (
                    ?, ?,
                    case when ? then now() else null end
                )
                """,
                id,
                locked ? 5 : 0,
                locked
        );

        return id;
    }

    // Guest ต้องไม่สามารถเข้าถึง API
    @Test
    void guestIsRejected() throws Exception {

        var response = mvc.perform(
                get(BASE).secure(true)
        ).andReturn().getResponse();

        assertEquals(401, response.getStatus());
    }

    // Employee ต้องไม่สามารถดูรายชื่อผู้ใช้ทั้งหมด
    @Test
    void employeeIsRejected() throws Exception {

        Long id = fixture(
                "-emp", "Test", "Employee",
                "ACTIVE", false
        );

        String employeeToken = issueToken(id);

        var response = mvc.perform(
                get(BASE).secure(true)
                    .header(
                        "Authorization",
                        "Bearer " + employeeToken
                    )
        ).andReturn().getResponse();

        assertEquals(403, response.getStatus());
    }

    // Admin สามารถเรียก API ได้
    @Test
    void adminCanListUsers() throws Exception {

        var response = mvc.perform(
                get(BASE).secure(true)
                    .header(
                        "Authorization",
                        "Bearer " + adminToken
                    )
        ).andReturn().getResponse();

        assertEquals(200, response.getStatus());

        var data = json.readTree(
                response.getContentAsByteArray()
        );

        assertEquals(0, data.get("page").asInt());
        assertEquals(10, data.get("size").asInt());
        assertTrue(data.get("totalElements").asLong() >= 1);

        for (var user : data.get("content")) {

            assertTrue(user.has("id"));
            assertTrue(user.has("username"));
            assertTrue(user.has("locked"));

            assertFalse(user.has("passwordHash"));
            assertFalse(user.has("password"));
            assertFalse(user.has("accessToken"));
            assertFalse(user.has("refreshToken"));
            assertFalse(user.has("sessionId"));
        }
    }

    // ค้นหาจาก Username แบบไม่แยกตัวพิมพ์
    @Test
    void searchesUsernameIgnoringCase() throws Exception {

        Long id = fixture(
                "-search", "Test", "Search",
                "ACTIVE", false
        );

        var response = mvc.perform(
                get(BASE).secure(true)
                    .header(
                        "Authorization",
                        "Bearer " + adminToken
                    )
                    .param(
                        "keyword",
                        prefix.toUpperCase(
                            java.util.Locale.ROOT
                        )
                    )
        ).andReturn().getResponse();

        assertEquals(200, response.getStatus());

        var data = json.readTree(
                response.getContentAsByteArray()
        );

        assertEquals(1, data.get("totalElements").asLong());
        assertEquals(
                id.longValue(),
                data.get("content").get(0).get("id").asLong()
        );
    }

    // Filter หลายเงื่อนไขพร้อมกัน
    @Test
    void combinesRoleStatusAndLockFilters() throws Exception {

        Long expected = fixture(
                "-a", "Test", "Locked",
                "ACTIVE", true
        );

        fixture(
                "-b", "Test", "Unlocked",
                "ACTIVE", false
        );

        fixture(
                "-c", "Test", "Suspended",
                "SUSPENDED", true
        );

        var response = mvc.perform(
                get(BASE).secure(true)
                    .header(
                        "Authorization",
                        "Bearer " + adminToken
                    )
                    .param("keyword", prefix)
                    .param("role", "EMPLOYEE")
                    .param("status", "ACTIVE")
                    .param("locked", "true")
        ).andReturn().getResponse();

        assertEquals(200, response.getStatus());

        var data = json.readTree(
                response.getContentAsByteArray()
        );

        assertEquals(1, data.get("totalElements").asLong());

        var user = data.get("content").get(0);

        assertEquals(expected.longValue(), user.get("id").asLong());
        assertTrue(user.get("locked").asBoolean());
    }

    // Pagination และ Sorting
    @Test
    void paginatesAndSortsUsers() throws Exception {

        for (int i = 0; i < 12; i++) {

            fixture(
                    "-%02d".formatted(i),
                    "Test", "Pagination",
                    "PENDING_ACTIVATION", false
            );
        }

        for (int page = 0; page < 2; page++) {

            var response = mvc.perform(
                    get(BASE).secure(true)
                        .header(
                            "Authorization",
                            "Bearer " + adminToken
                        )
                        .param("keyword", prefix)
                        .param("page", Integer.toString(page))
                        .param("size", "10")
                        .param("sort", "username,asc")
            ).andReturn().getResponse();

            assertEquals(200, response.getStatus());

            var data = json.readTree(
                    response.getContentAsByteArray()
            );

            assertEquals(12, data.get("totalElements").asLong());
            assertEquals(2, data.get("totalPages").asInt());
            assertEquals(page, data.get("page").asInt());

            var content = data.get("content");

            assertEquals(page == 0 ? 10 : 2, content.size());

            for (int i = 0; i < content.size(); i++) {

                assertEquals(
                    prefix + "-%02d".formatted(page * 10 + i),
                    content.get(i).get("username").asString()
                );
            }
        }
    }

    // ค้นหาไม่พบข้อมูล
    @Test
    void returnsEmptyPageWhenNoMatch() throws Exception {

        var response = mvc.perform(
                get(BASE).secure(true)
                    .header(
                        "Authorization",
                        "Bearer " + adminToken
                    )
                    .param("keyword", UUID.randomUUID().toString())
        ).andReturn().getResponse();

        assertEquals(200, response.getStatus());

        var data = json.readTree(
                response.getContentAsByteArray()
        );

        assertEquals(0, data.get("totalElements").asLong());
        assertEquals(0, data.get("content").size());
    }

    // Parameter ผิดต้องได้ HTTP 400
    @Test
    void rejectsInvalidParameters() throws Exception {

        String[][] invalid = {
                {"page", "-1"},
                {"page", "abc"},
                {"size", "101"},
                {"sort", "passwordHash,asc"},
                {"role", "UNKNOWN"},
                {"status", "UNKNOWN"},
                {"locked", "invalid"}
        };

        for (String[] parameter : invalid) {

            var response = mvc.perform(
                    get(BASE).secure(true)
                        .header(
                            "Authorization",
                            "Bearer " + adminToken
                        )
                        .param(parameter[0], parameter[1])
            ).andReturn().getResponse();

            assertEquals(
                    400,
                    response.getStatus(),
                    parameter[0]
            );

            var data = json.readTree(
                    response.getContentAsByteArray()
            );

            assertEquals(
                    "INVALID_INPUT",
                    data.get("error").asString()
            );
        }
    }

    // Helper สำหรับเรียก User List API ด้วย Admin Token
    private tools.jackson.databind.JsonNode listUsers(
            String... parameters
    ) throws Exception {

        var request = get(BASE)
                .secure(true)
                .header("Authorization", "Bearer " + adminToken);

        for (int i = 0; i < parameters.length; i += 2) {
            request.param(parameters[i], parameters[i + 1]);
        }

        var response = mvc.perform(request)
                .andReturn().getResponse();

        assertEquals(200, response.getStatus());

        return json.readTree(response.getContentAsByteArray());
    }

    // IT-09: ค้นหาทุก Field ที่รองรับ
    @Test
    void searchesAllSupportedFields() throws Exception {

        Long id = fixture(
                "-fields",
                "สมชาย" + prefix,
                "ใจดี",
                "ACTIVE",
                false
        );

        String[] keywords = {
                "สมชาย" + prefix,
                "ใจดี",
                "สมชาย" + prefix + " ใจดี",
                prefix + "-fields",
                prefix + "-fields@example.org"
        };

        for (String keyword : keywords) {

            var data = listUsers("keyword", keyword);

            boolean found = false;

            for (var user : data.get("content")) {
                if (user.get("id").asLong() == id.longValue()) {
                    found = true;
                }
            }

            assertTrue(found, "Search failed: " + keyword);
        }
    }

    // IT-10: Wildcard ต้องถูกค้นหาเป็นตัวอักษรจริง
    @Test
    void searchesLiteralWildcardCharacters() throws Exception {

        Long expected = fixture(
                "-literal",
                prefix + "_100%!",
                "Literal",
                "ACTIVE",
                false
        );

        fixture(
                "-other",
                prefix + "X100ABC!",
                "Other",
                "ACTIVE",
                false
        );

        String[] keywords = {
                prefix + "_",
                prefix + "_100%",
                prefix + "_100%!"
        };

        for (String keyword : keywords) {

            var data = listUsers("keyword", keyword);

            assertEquals(
                    1,
                    data.get("totalElements").asLong()
            );

            assertEquals(
                    expected.longValue(),
                    data.get("content").get(0).get("id").asLong()
            );
        }
    }

    // IT-11: Username Sorting ทั้งสองทิศทาง
    @Test
    void sortsUsernameBothDirections() throws Exception {

        Long a = fixture(
                "-a", "Test", "A", "ACTIVE", false
        );

        Long b = fixture(
                "-b", "Test", "B", "ACTIVE", false
        );

        var asc = listUsers(
                "keyword", prefix,
                "sort", "username,asc"
        );

        var desc = listUsers(
                "keyword", prefix,
                "sort", "username,desc"
        );

        assertEquals(
                a.longValue(),
                asc.get("content").get(0).get("id").asLong()
        );

        assertEquals(
                b.longValue(),
                desc.get("content").get(0).get("id").asLong()
        );
    }

    // IT-12: Full Name Sorting
    @Test
    void sortsFullNameBothDirections() throws Exception {

        Long a = fixture(
                "-z", "Alice", "Alpha", "ACTIVE", false
        );

        Long b = fixture(
                "-a", "Alice", "Beta", "ACTIVE", false
        );

        Long c = fixture(
                "-b", "Bob", "Alpha", "ACTIVE", false
        );

        var asc = listUsers(
                "keyword", prefix,
                "sort", "name,asc"
        ).get("content");

        var desc = listUsers(
                "keyword", prefix,
                "sort", "name,desc"
        ).get("content");

        assertEquals(a.longValue(), asc.get(0).get("id").asLong());
        assertEquals(b.longValue(), asc.get(1).get("id").asLong());
        assertEquals(c.longValue(), asc.get(2).get("id").asLong());

        assertEquals(c.longValue(), desc.get(0).get("id").asLong());
        assertEquals(b.longValue(), desc.get(1).get("id").asLong());
        assertEquals(a.longValue(), desc.get(2).get("id").asLong());
    }

    // IT-13: CreatedAt และ ID Tie-breaker
    @Test
    void sortsCreatedAtWithStableTieBreaker() throws Exception {

        Long a = fixture(
                "-a", "Test", "A", "ACTIVE", false
        );

        Long b = fixture(
                "-b", "Test", "B", "ACTIVE", false
        );

        Long c = fixture(
                "-c", "Test", "C", "ACTIVE", false
        );

        jdbc.update("""
                update public.users
                set created_at = now() - interval '2 days'
                where id in (?, ?)
                """, a, b);

        jdbc.update("""
                update public.users
                set created_at = now() - interval '1 day'
                where id = ?
                """, c);

        var asc = listUsers(
                "keyword", prefix,
                "sort", "createdAt,asc"
        ).get("content");

        var desc = listUsers(
                "keyword", prefix,
                "sort", "createdAt,desc"
        ).get("content");

        assertEquals(a.longValue(), asc.get(0).get("id").asLong());
        assertEquals(b.longValue(), asc.get(1).get("id").asLong());
        assertEquals(c.longValue(), asc.get(2).get("id").asLong());

        assertEquals(c.longValue(), desc.get(0).get("id").asLong());
        assertEquals(b.longValue(), desc.get(1).get("id").asLong());
        assertEquals(a.longValue(), desc.get(2).get("id").asLong());
    }

    // IT-14: แสดงบัญชีครบทั้ง 4 สถานะ
    @Test
    void includesAllAccountStatuses() throws Exception {

        String[] statuses = {
                "PENDING_ACTIVATION",
                "ACTIVE",
                "SUSPENDED",
                "INACTIVE"
        };

        for (int i = 0; i < statuses.length; i++) {

            fixture(
                    "-status" + i,
                    "Test",
                    "Status",
                    statuses[i],
                    false
            );
        }

        var all = listUsers("keyword", prefix);

        assertEquals(4, all.get("totalElements").asLong());

        for (String status : statuses) {

            var filtered = listUsers(
                    "keyword", prefix,
                    "status", status
            );

            assertEquals(
                    1,
                    filtered.get("totalElements").asLong()
            );

            assertEquals(
                    status,
                    filtered.get("content")
                            .get(0).get("status").asString()
            );
        }
    }

    // IT-15: ข้อมูล Login Security ไม่ครบ
    @Test
    void includesUserWithoutLoginSecurity() throws Exception {

        Long id = fixture(
                "-missing",
                "Test",
                "Missing",
                "PENDING_ACTIVATION",
                false
        );

        jdbc.update("""
                delete from public.user_login_security
                where user_id = ?
                """, id);

        var data = listUsers("keyword", prefix);

        assertEquals(1, data.get("totalElements").asLong());

        var user = data.get("content").get(0);

        assertEquals(id.longValue(), user.get("id").asLong());
        assertFalse(user.get("locked").asBoolean());

        var locked = listUsers(
                "keyword", prefix,
                "locked", "true"
        );

        assertEquals(0, locked.get("totalElements").asLong());
    }

    // IT-16: ขอหน้าที่เกินจำนวนหน้าทั้งหมด
    @Test
    void returnsEmptyContentForOutOfRangePage() throws Exception {

        fixture(
                "-page", "Test", "Page", "ACTIVE", false
        );

        var data = listUsers(
                "keyword", prefix,
                "page", "5",
                "size", "10"
        );

        assertEquals(5, data.get("page").asInt());
        assertEquals(1, data.get("totalElements").asLong());
        assertEquals(1, data.get("totalPages").asInt());
        assertEquals(0, data.get("content").size());
    }

    // IT-17: JWT ที่ไม่มี Session ในฐานข้อมูลแล้ว
    @Test
    void rejectsTokenWithoutLiveSession() throws Exception {

        Long id = fixture(
                "-session",
                "Test",
                "Session",
                "ACTIVE",
                false
        );

        jdbc.update("""
                update public.users
                set role = 'ADMIN'
                where id = ?
                """, id);

        String token = issueToken(id);

        // ยืนยันว่า Token ใช้งานได้ก่อน
        var before = mvc.perform(
                get(BASE).secure(true)
                    .header("Authorization", "Bearer " + token)
        ).andReturn().getResponse();

        assertEquals(200, before.getStatus());

        // ลบเฉพาะ Session จำลองใน Test Transaction
        jdbc.update("""
                delete from public.auth_sessions
                where user_id = ?
                """, id);

        em.clear();

        var after = mvc.perform(
                get(BASE).secure(true)
                    .header("Authorization", "Bearer " + token)
        ).andReturn().getResponse();

        assertEquals(401, after.getStatus());
    }

}
