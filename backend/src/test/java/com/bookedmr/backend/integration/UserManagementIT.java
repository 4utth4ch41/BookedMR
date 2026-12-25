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

    @Autowired org.springframework.transaction.PlatformTransactionManager usr09Manager;

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.bookedmr.backend.audit.repository.AuditLogRepository usr09Audits;

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.bookedmr.backend.booking.service.BookingCancellationService usr09Bookings;

    private final JsonMapper json = new JsonMapper();

    private MockMvc mvc;
    private String adminToken;
    private String prefix;

    @org.junit.jupiter.api.io.TempDir
    static java.nio.file.Path avatarDir;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {

        registry.add("bookedmr.avatar.directory", () -> avatarDir.resolve("private").toString());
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


    // ==========================================
    // USR-04 Profile Management Tests
    // ==========================================

    private org.springframework.mock.web.MockHttpServletResponse
            profilePatch(
                String path,
                String token,
                String body,
                boolean includeCsrf
            ) throws Exception {

        var request =
            org.springframework.test.web.servlet.request
                .MockMvcRequestBuilders.patch(path)
                .secure(true)
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(body);

        if (includeCsrf) {
            var csrf = mvc.perform(
                get("/api/auth/csrf").secure(true)
            ).andReturn().getResponse();

            assertEquals(200, csrf.getStatus());

            request.cookie(
                csrf.getCookie("__Host-XSRF-TOKEN")
            );

            request.header(
                "X-XSRF-TOKEN",
                json.readTree(csrf.getContentAsByteArray())
                    .get("token").asString()
            );
        }

        return mvc.perform(request)
                .andReturn().getResponse();
    }

    private int profileGet(String path, String token)
            throws Exception {

        return mvc.perform(
            get(path).secure(true)
                .header("Authorization", "Bearer " + token)
        ).andReturn().getResponse().getStatus();
    }

    private String storedEmail(Long id) {
        return jdbc.queryForObject(
            "select email from public.users where id = ?",
            String.class, id
        );
    }

    private String emailBody(String email) {
        return """
            {
                "email":"%s",
                "reason":"Correct employee email",
                "confirmed":true
            }
            """.formatted(email);
    }

    // 01: Employee อ่านโปรไฟล์ตนเอง
    @Test
    void readsOwnProfile() throws Exception {

        Long id = fixture(
            "-self", "Original", "Name", "ACTIVE", false
        );

        var response = mvc.perform(
            get("/api/users/me").secure(true)
                .header("Authorization",
                    "Bearer " + issueToken(id))
        ).andReturn().getResponse();

        assertEquals(200, response.getStatus());

        var data = json.readTree(
            response.getContentAsByteArray()
        );

        assertEquals(id.longValue(), data.get("id").asLong());
        assertEquals("Original", data.get("firstName").asString());
        assertFalse(data.has("passwordHash"));
        assertFalse(data.has("accessToken"));
    }

    // 02: Guest อ่านโปรไฟล์ไม่ได้
    @Test
    void rejectsGuestProfileAccess() throws Exception {
        assertEquals(401, mvc.perform(
            get("/api/users/me").secure(true)
        ).andReturn().getResponse().getStatus());
    }

    // 03: Admin ดูรายละเอียด Employee
    @Test
    void adminReadsEmployeeDetail() throws Exception {

        Long id = fixture(
            "-detail", "Test", "Employee", "ACTIVE", false
        );

        var response = mvc.perform(
            get(BASE + "/" + id).secure(true)
                .header("Authorization", "Bearer " + adminToken)
        ).andReturn().getResponse();

        assertEquals(200, response.getStatus());

        var data = json.readTree(
            response.getContentAsByteArray()
        );

        assertEquals(id.longValue(),
            data.get("profile").get("id").asLong());

        assertFalse(data.get("locked").asBoolean());
        assertFalse(data.get("profile").has("passwordHash"));
    }

    // 04: Employee ดูรายละเอียดผ่าน Admin API ไม่ได้
    @Test
    void rejectsEmployeeDetailAccess() throws Exception {

        Long id = fixture(
            "-denied", "Test", "Employee", "ACTIVE", false
        );

        assertEquals(403,
            profileGet(BASE + "/" + id, issueToken(id)));
    }

    // 05: ไม่พบ User
    @Test
    void returnsNotFoundForMissingUser() throws Exception {

        assertEquals(404,
            profileGet(BASE + "/" + Long.MAX_VALUE, adminToken));
    }

    // 06: แก้ไขชื่อและนามสกุลตนเอง
    @Test
    void updatesOwnProfile() throws Exception {

        Long id = fixture(
            "-update", "Original", "Name", "ACTIVE", false
        );

        String oldEmail = storedEmail(id);
        String token = issueToken(id);

        var response = profilePatch(
            "/api/users/me", token,
            """
            {"firstName":"สมชาย","lastName":"ใจดี"}
            """, true
        );

        assertEquals(200, response.getStatus());

        em.flush();
        em.clear();

        assertEquals("สมชาย", jdbc.queryForObject(
            "select first_name from public.users where id = ?",
            String.class, id
        ));

        assertEquals("ใจดี", jdbc.queryForObject(
            "select last_name from public.users where id = ?",
            String.class, id
        ));

        assertEquals(oldEmail, storedEmail(id));
        assertEquals(200, profileGet("/api/users/me", token));
    }

    // 07: Admin แก้ไขชื่อ Employee
    @Test
    void adminUpdatesEmployeeProfile() throws Exception {

        Long id = fixture(
            "-edit", "Original", "Name", "ACTIVE", false
        );

        assertEquals(200, profilePatch(
            BASE + "/" + id + "/profile",
            adminToken,
            """
            {"firstName":"Updated","lastName":"Employee"}
            """, true
        ).getStatus());

        em.flush();
        em.clear();

        assertEquals("Updated", jdbc.queryForObject(
            "select first_name from public.users where id = ?",
            String.class, id
        ));
    }

    // 08: ป้องกัน PATCH ที่ไม่มี CSRF
    @Test
    void rejectsProfileUpdateWithoutCsrf() throws Exception {

        Long id = fixture(
            "-csrf", "Original", "Name", "ACTIVE", false
        );

        assertEquals(403, profilePatch(
            "/api/users/me", issueToken(id),
            """
            {"firstName":"Updated","lastName":"Name"}
            """, false
        ).getStatus());
    }

    // 09: เปลี่ยนอีเมลโดย Admin และเพิกถอน Session
    @Test
    void emailChangeRevokesAllTargetSessions() throws Exception {

        Long id = fixture(
            "-email", "Test", "Employee", "ACTIVE", false
        );

        String firstSession = issueToken(id);
        String secondSession = issueToken(id);
        String email = prefix + "-new@example.org";

        assertEquals(200,
            profileGet("/api/users/me", firstSession));

        assertEquals(200,
            profileGet("/api/users/me", secondSession));

        assertEquals(200, profilePatch(
            BASE + "/" + id + "/email",
            adminToken, emailBody(email), true
        ).getStatus());

        em.flush();
        em.clear();

        assertEquals(email, storedEmail(id));

        assertEquals(401,
            profileGet("/api/users/me", firstSession));

        assertEquals(401,
            profileGet("/api/users/me", secondSession));

        assertEquals(200,
            profileGet("/api/users/me", adminToken));

        assertEquals(0L, jdbc.queryForObject("""
            select count(*) from public.auth_sessions
            where user_id = ? and revoked_at is null
            """, Long.class, id).longValue());

        assertEquals("ACTIVE", jdbc.queryForObject(
            "select status from public.users where id = ?",
            String.class, id
        ));

        assertEquals("EMPLOYEE", jdbc.queryForObject(
            "select role from public.users where id = ?",
            String.class, id
        ));

        assertEquals(1L, jdbc.queryForObject("""
            select count(*) from public.audit_logs
            where module = 'M02'
              and event_type = 'EMPLOYEE_EMAIL_CHANGED'
              and entity_id = ?
              and outcome = 'SUCCESS'
            """, Long.class, id.toString()).longValue());
    }

    // 10: เปลี่ยนอีเมล Pending Account ได้
    @Test
    void changesPendingAccountEmail() throws Exception {

        Long id = fixture(
            "-pending", "Test", "Pending",
            "PENDING_ACTIVATION", false
        );

        String email = prefix + "-pending-new@example.org";

        assertEquals(200, profilePatch(
            BASE + "/" + id + "/email",
            adminToken, emailBody(email), true
        ).getStatus());

        em.flush();
        em.clear();

        assertEquals(email, storedEmail(id));

        assertEquals("PENDING_ACTIVATION", jdbc.queryForObject(
            "select status from public.users where id = ?",
            String.class, id
        ));
    }


    // ==========================================
    // USR-04 Final Security Verification
    // ==========================================

    // 11: ตรวจสอบชื่อที่ไม่ถูกต้อง
    @Test
    void rejectsInvalidProfileNames() throws Exception {

        Long id = fixture(
            "-names", "Original", "Name", "ACTIVE", false
        );

        String token = issueToken(id);

        for (String body : java.util.List.of(
            "{}",
            "{\"firstName\":\"\",\"lastName\":\"Name\"}",
            "{\"firstName\":\"   \",\"lastName\":\"Name\"}",
            "{\"firstName\":\"Name\",\"lastName\":null}",
            "{\"firstName\":\"" + "a".repeat(101)
                + "\",\"lastName\":\"Name\"}"
        )) {
            assertEquals(400, profilePatch(
                "/api/users/me", token, body, true
            ).getStatus());
        }

        assertEquals("Original", jdbc.queryForObject(
            "select first_name from public.users where id = ?",
            String.class, id
        ));
    }

    // 12: ป้องกัน Mass Assignment
    @Test
    void profileCannotChangeProtectedFields() throws Exception {

        Long id = fixture(
            "-mass", "Original", "Name", "ACTIVE", false
        );

        String email = storedEmail(id);

        String username = jdbc.queryForObject(
            "select username from public.users where id = ?",
            String.class, id
        );

        String hash = jdbc.queryForObject(
            "select password_hash from public.users where id = ?",
            String.class, id
        );

        var response = profilePatch(
            "/api/users/me", issueToken(id),
            """
            {
                "firstName":"Updated",
                "lastName":"Name",
                "username":"unauthorized",
                "email":"unauthorized@example.org",
                "role":"ADMIN",
                "status":"INACTIVE",
                "passwordHash":"unauthorized"
            }
            """, true
        );

        assertTrue(response.getStatus() == 200
                || response.getStatus() == 400);

        em.flush();
        em.clear();

        assertEquals(email, storedEmail(id));

        assertEquals(username, jdbc.queryForObject(
            "select username from public.users where id = ?",
            String.class, id
        ));

        assertEquals("EMPLOYEE", jdbc.queryForObject(
            "select role from public.users where id = ?",
            String.class, id
        ));

        assertEquals("ACTIVE", jdbc.queryForObject(
            "select status from public.users where id = ?",
            String.class, id
        ));

        assertTrue(hash.equals(jdbc.queryForObject(
            "select password_hash from public.users where id = ?",
            String.class, id
        )));
    }

    // 13: Employee เรียก Admin Mutation API ไม่ได้
    @Test
    void employeeCannotUseAdminMutationApis() throws Exception {

        Long id = fixture(
            "-employee", "Test", "Employee", "ACTIVE", false
        );

        String token = issueToken(id);

        assertEquals(403, profilePatch(
            BASE + "/" + id + "/profile", token,
            """
            {"firstName":"Unauthorized","lastName":"Name"}
            """, true
        ).getStatus());

        assertEquals(403, profilePatch(
            BASE + "/" + id + "/email", token,
            emailBody(prefix + "-denied@example.org"), true
        ).getStatus());
    }

    // 14: Admin Account ไม่สามารถถูกแก้ไขผ่าน Employee API
    @Test
    void employeeApisCannotModifyAdminAccounts() throws Exception {

        Long id = jdbc.queryForObject("""
            select id from public.users
            where role = 'ADMIN' and status = 'ACTIVE'
            order by id limit 1
            """, Long.class);

        assertEquals(403, profilePatch(
            BASE + "/" + id + "/profile", adminToken,
            """
            {"firstName":"Unauthorized","lastName":"Name"}
            """, true
        ).getStatus());

        assertEquals(403, profilePatch(
            BASE + "/" + id + "/email", adminToken,
            emailBody(prefix + "-admin@example.org"), true
        ).getStatus());
    }

    // 15: ตรวจสอบ Email Domain และรูปแบบ
    @Test
    void rejectsInvalidEmailAddresses() throws Exception {

        Long id = fixture(
            "-domain", "Test", "Employee", "ACTIVE", false
        );

        String oldEmail = storedEmail(id);

        for (String email : java.util.List.of(
            "invalid-email",
            "employee@unauthorized.invalid",
            "employee@sub.example.org",
            ""
        )) {
            assertEquals(400, profilePatch(
                BASE + "/" + id + "/email",
                adminToken, emailBody(email), true
            ).getStatus());
        }

        assertEquals(oldEmail, storedEmail(id));
    }

    // 16: ป้องกัน Email ซ้ำแบบ Case-insensitive
    @Test
    void rejectsDuplicateEmail() throws Exception {

        Long first = fixture(
            "-duplicate1", "First", "Employee", "ACTIVE", false
        );

        Long second = fixture(
            "-duplicate2", "Second", "Employee", "ACTIVE", false
        );

        String oldEmail = storedEmail(first);

        assertEquals(409, profilePatch(
            BASE + "/" + first + "/email", adminToken,
            emailBody(storedEmail(second)
                .toUpperCase(java.util.Locale.ROOT)), true
        ).getStatus());

        assertEquals(oldEmail, storedEmail(first));
    }

    // 17: ไม่อนุญาตให้เปลี่ยน Email เป็นค่าเดิม
    @Test
    void rejectsUnchangedEmail() throws Exception {

        Long id = fixture(
            "-same", "Test", "Employee", "ACTIVE", false
        );

        assertEquals(409, profilePatch(
            BASE + "/" + id + "/email",
            adminToken, emailBody(storedEmail(id)), true
        ).getStatus());
    }

    // 18: ต้องมีเหตุผลและ Confirmation
    @Test
    void requiresEmailChangeReasonAndConfirmation()
            throws Exception {

        Long id = fixture(
            "-reason", "Test", "Employee", "ACTIVE", false
        );

        String email = prefix + "-reason-new@example.org";

        for (String body : java.util.List.of(
            """
            {"email":"%s","confirmed":true}
            """.formatted(email),
            """
            {"email":"%s","reason":"abc","confirmed":true}
            """.formatted(email),
            """
            {"email":"%s","reason":"Valid reason","confirmed":false}
            """.formatted(email),
            """
            {"email":"%s","reason":"Valid reason"}
            """.formatted(email),
            """
            {"email":"%s","reason":"%s","confirmed":true}
            """.formatted(email, "a".repeat(501))
        )) {
            assertEquals(400, profilePatch(
                BASE + "/" + id + "/email",
                adminToken, body, true
            ).getStatus());
        }
    }

    // 19: Email Change ไม่เปลี่ยน Account Status หรือ Login Lock
    @Test
    void emailChangePreservesStatusAndLock() throws Exception {

        for (String status : java.util.List.of(
            "ACTIVE", "SUSPENDED", "INACTIVE"
        )) {

            String suffix = status.toLowerCase(
                java.util.Locale.ROOT
            );

            Long id = fixture(
                "-" + suffix, "Test", "Employee", status, true
            );

            String email = prefix + "-new-" + suffix
                + "@example.org";

            assertEquals(200, profilePatch(
                BASE + "/" + id + "/email",
                adminToken, emailBody(email), true
            ).getStatus());

            em.flush();
            em.clear();

            assertEquals(status, jdbc.queryForObject(
                "select status from public.users where id = ?",
                String.class, id
            ));

            assertEquals(5, jdbc.queryForObject("""
                select failed_attempts
                from public.user_login_security
                where user_id = ?
                """, Integer.class, id).intValue());

            assertNotNull(jdbc.queryForObject("""
                select locked_at
                from public.user_login_security
                where user_id = ?
                """, java.sql.Timestamp.class, id));

            assertEquals(email, storedEmail(id));
        }
    }

    // 20: เพิกถอน Activation Token เดิม
    @Test
    void emailChangeRevokesActivationToken() throws Exception {

        Long id = fixture(
            "-activation", "Test", "Pending",
            "PENDING_ACTIVATION", false
        );

        var generator =
            new com.bookedmr.backend.auth.security.SecureTokenGenerator();

        String raw = generator.generate();

        var token =
            new com.bookedmr.backend.auth.entity.AccountActivationToken(
                id,
                generator.hash(raw),
                com.bookedmr.backend.auth.enums
                    .ActivationTokenPurpose.INITIAL_INVITATION,
                null,
                Instant.now()
            );

        em.persist(token);
        em.flush();

        Long tokenId = token.getId();

        assertEquals(200, profilePatch(
            BASE + "/" + id + "/email", adminToken,
            emailBody(prefix + "-activation-new@example.org"),
            true
        ).getStatus());

        em.flush();
        em.clear();

        assertNotNull(jdbc.queryForObject("""
            select revoked_at
            from public.account_activation_tokens
            where id = ?
            """, java.sql.Timestamp.class, tokenId));

        assertNull(jdbc.queryForObject("""
            select used_at
            from public.account_activation_tokens
            where id = ?
            """, java.sql.Timestamp.class, tokenId));

        // USR-09 GAP-03: a revoked link must fail at the real public endpoint.
        assertUsr09RevokedLink("/api/auth/activate", raw);
        em.flush();
        em.clear();

        assertEquals("PENDING_ACTIVATION", storedStatus(id));
        assertEquals(prefix + "-activation-new@example.org", storedEmail(id));
        assertTrue(jdbc.queryForObject("""
            select password_hash is null from public.users where id = ?
            """, Boolean.class, id));
        assertNull(jdbc.queryForObject("""
            select used_at from public.account_activation_tokens where id = ?
            """, java.sql.Timestamp.class, tokenId));
    }

    // 21: เพิกถอน Password Reset Token เดิม
    @Test
    void emailChangeRevokesPasswordResetToken() throws Exception {

        Long id = fixture(
            "-reset", "Test", "Employee", "ACTIVE", false
        );

        var generator =
            new com.bookedmr.backend.auth.security.SecureTokenGenerator();

        String raw = generator.generate();
        String originalHash = jdbc.queryForObject(
            "select password_hash from public.users where id = ?", String.class, id);

        var token =
            new com.bookedmr.backend.auth.entity.PasswordResetToken(
                id,
                generator.hash(raw),
                Instant.now()
            );

        em.persist(token);
        em.flush();

        Long tokenId = token.getId();

        assertEquals(200, profilePatch(
            BASE + "/" + id + "/email", adminToken,
            emailBody(prefix + "-reset-new@example.org"),
            true
        ).getStatus());

        em.flush();
        em.clear();

        assertNotNull(jdbc.queryForObject("""
            select revoked_at
            from public.password_reset_tokens
            where id = ?
            """, java.sql.Timestamp.class, tokenId));

        assertNull(jdbc.queryForObject("""
            select used_at
            from public.password_reset_tokens
            where id = ?
            """, java.sql.Timestamp.class, tokenId));

        assertUsr09RevokedLink("/api/auth/reset-password", raw);
        em.flush();
        em.clear();

        assertEquals("ACTIVE", storedStatus(id));
        assertEquals(prefix + "-reset-new@example.org", storedEmail(id));
        // Never print either password hash in assertion failures.
        assertTrue(originalHash.equals(jdbc.queryForObject(
            "select password_hash from public.users where id = ?",
            String.class, id)), "Reset must not change the password");
        assertNull(jdbc.queryForObject("""
            select used_at from public.password_reset_tokens where id = ?
            """, java.sql.Timestamp.class, tokenId));
    }

    // 22: เพิกถอน Refresh Token ทุก Session
    @Test
    void emailChangeRevokesRefreshTokens() throws Exception {

        Long id = fixture(
            "-refresh", "Test", "Employee", "ACTIVE", false
        );

        var generator =
            new com.bookedmr.backend.auth.security.SecureTokenGenerator();

        for (int i = 0; i < 2; i++) {

            Instant now = Instant.now();

            var session = sessions.save(
                new AuthSession(id, now)
            );

            em.flush();

            em.persist(
                new com.bookedmr.backend.auth.entity.RefreshToken(
                    session.getId(),
                    generator.hash(generator.generate()),
                    now,
                    session.getExpiresAt()
                )
            );
        }

        em.flush();

        assertEquals(200, profilePatch(
            BASE + "/" + id + "/email", adminToken,
            emailBody(prefix + "-refresh-new@example.org"),
            true
        ).getStatus());

        em.flush();
        em.clear();

        assertEquals(2L, jdbc.queryForObject("""
            select count(*)
            from public.refresh_tokens r
            join public.auth_sessions s
                on s.id = r.session_id
            where s.user_id = ?
              and r.revoked_at is not null
              and s.revoked_at is not null
            """, Long.class, id).longValue());
    }

    // 23: คำขอที่ไม่ผ่าน Validation ต้องไม่เพิกถอน Session
    @Test
    void rejectedEmailChangePreservesSession() throws Exception {

        Long id = fixture(
            "-preserve", "Test", "Employee", "ACTIVE", false
        );

        String token = issueToken(id);
        String oldEmail = storedEmail(id);

        assertEquals(400, profilePatch(
            BASE + "/" + id + "/email", adminToken,
            emailBody("invalid@unauthorized.invalid"), true
        ).getStatus());

        assertEquals(oldEmail, storedEmail(id));
        assertEquals(200, profileGet("/api/users/me", token));

        assertEquals(0L, jdbc.queryForObject("""
            select count(*) from public.audit_logs
            where module = 'M02'
              and event_type = 'EMPLOYEE_EMAIL_CHANGED'
              and entity_id = ?
              and outcome = 'SUCCESS'
            """, Long.class, id.toString()).longValue());
    }

    // 24: ตรวจสอบ Audit Reason และไม่เก็บ Email ใน Metadata
    @Test
    void emailChangeAuditsReasonWithoutEmail() throws Exception {

        Long id = fixture(
            "-audit", "Test", "Employee", "ACTIVE", false
        );

        String oldEmail = storedEmail(id);
        String newEmail = prefix + "-audit-new@example.org";

        assertEquals(200, profilePatch(
            BASE + "/" + id + "/email",
            adminToken, emailBody(newEmail), true
        ).getStatus());

        em.flush();
        em.clear();

        String metadata = jdbc.queryForObject("""
            select cast(metadata as text)
            from public.audit_logs
            where module = 'M02'
              and event_type = 'EMPLOYEE_EMAIL_CHANGED'
              and entity_id = ?
              and outcome = 'SUCCESS'
            """, String.class, id.toString());

        assertNotNull(metadata);

        assertEquals("Correct employee email",
            json.readTree(metadata).get("reason").asString());

        assertFalse(metadata.contains(oldEmail));
        assertFalse(metadata.contains(newEmail));
    }


    // ==========================================
    // USR-05 Account Status Management
    // ==========================================

    private String statusBody(String status) {
        return """
            {
                "status":"%s",
                "reason":"Account management request",
                "confirmed":true
            }
            """.formatted(status);
    }

    private int changeStatus(Long id, String status)
            throws Exception {

        int result = profilePatch(
            BASE + "/" + id + "/status",
            adminToken,
            statusBody(status),
            true
        ).getStatus();

        if (result == 200) {
            em.flush();
            em.clear();
        }

        return result;
    }

    private String storedStatus(Long id) {
        return jdbc.queryForObject(
            "select status from public.users where id = ?",
            String.class, id
        );
    }

    // 01: Suspend และ Restore บัญชี
    @Test
    void suspendsAndRestoresEmployee() throws Exception {

        Long id = fixture(
            "-suspend", "Test", "Employee", "ACTIVE", false
        );

        String token = issueToken(id);

        assertEquals(200, changeStatus(id, "SUSPENDED"));
        assertEquals("SUSPENDED", storedStatus(id));

        assertEquals(401,
            profileGet("/api/users/me", token));

        assertEquals(200, changeStatus(id, "ACTIVE"));
        assertEquals("ACTIVE", storedStatus(id));

        // Session เก่าต้องไม่กลับมาใช้งานได้
        assertEquals(401,
            profileGet("/api/users/me", token));

        assertEquals(200,
            profileGet("/api/users/me", issueToken(id)));
    }

    // 02: Deactivate และ Reactivate บัญชีเดิม
    @Test
    void deactivatesAndReactivatesEmployee() throws Exception {

        Long id = fixture(
            "-deactivate", "Test", "Employee", "ACTIVE", false
        );

        String email = storedEmail(id);
        String hash = jdbc.queryForObject(
            "select password_hash from public.users where id = ?",
            String.class, id
        );

        String token = issueToken(id);

        assertEquals(200, changeStatus(id, "INACTIVE"));
        assertEquals("INACTIVE", storedStatus(id));

        assertEquals(401,
            profileGet("/api/users/me", token));

        assertEquals(200, changeStatus(id, "ACTIVE"));
        assertEquals("ACTIVE", storedStatus(id));

        assertEquals(email, storedEmail(id));

        assertTrue(hash.equals(jdbc.queryForObject(
            "select password_hash from public.users where id = ?",
            String.class, id
        )));

        assertEquals(401,
            profileGet("/api/users/me", token));
    }

    // 03: ปิดบัญชีจาก SUSPENDED
    @Test
    void deactivatesSuspendedEmployee() throws Exception {

        Long id = fixture(
            "-suspended", "Test", "Employee",
            "SUSPENDED", false
        );

        assertEquals(200, changeStatus(id, "INACTIVE"));
        assertEquals("INACTIVE", storedStatus(id));
    }

    // 04: ยกเลิก Pending และคืนสถานะ Pending
    @Test
    void cancelsAndRestoresPendingAccount() throws Exception {

        Long id = fixture(
            "-pending-status", "Test", "Pending",
            "PENDING_ACTIVATION", false
        );

        assertEquals(200, changeStatus(id, "INACTIVE"));
        assertEquals("INACTIVE", storedStatus(id));

        assertEquals(200,
            changeStatus(id, "PENDING_ACTIVATION"));

        assertEquals("PENDING_ACTIVATION", storedStatus(id));

        assertNull(jdbc.queryForObject(
            "select activated_at from public.users where id = ?",
            java.sql.Timestamp.class, id
        ));
    }

    // 05: ห้ามเปิดบัญชีที่ไม่เคย Activate เป็น ACTIVE
    @Test
    void rejectsActivationByStatusApi() throws Exception {

        Long id = fixture(
            "-bad-activate", "Test", "Pending",
            "INACTIVE", false
        );

        assertEquals(409, changeStatus(id, "ACTIVE"));
        assertEquals("INACTIVE", storedStatus(id));
    }

    // 06: ห้ามเปลี่ยนสถานะผิด Transition
    @Test
    void rejectsInvalidStatusTransitions() throws Exception {

        Long id = fixture(
            "-transition", "Test", "Employee", "ACTIVE", false
        );

        assertEquals(409,
            changeStatus(id, "PENDING_ACTIVATION"));

        assertEquals(409,
            changeStatus(id, "ACTIVE"));

        assertEquals("ACTIVE", storedStatus(id));
    }

    // 07: Employee ไม่มีสิทธิ์เปลี่ยนสถานะ
    @Test
    void employeeCannotChangeAccountStatus() throws Exception {

        Long id = fixture(
            "-denied-status", "Test", "Employee",
            "ACTIVE", false
        );

        assertEquals(403, profilePatch(
            BASE + "/" + id + "/status",
            issueToken(id),
            statusBody("SUSPENDED"),
            true
        ).getStatus());

        assertEquals("ACTIVE", storedStatus(id));
    }

    // 08: ห้ามเปลี่ยนสถานะ Admin
    @Test
    void cannotChangeAdminAccountStatus() throws Exception {

        Long id = jdbc.queryForObject("""
            select id from public.users
            where role = 'ADMIN' and status = 'ACTIVE'
            order by id limit 1
            """, Long.class);

        assertEquals(403, changeStatus(id, "SUSPENDED"));
        assertEquals("ACTIVE", storedStatus(id));
    }

    // 09: ตรวจสอบ Reason และ Confirmation
    @Test
    void requiresStatusReasonAndConfirmation()
            throws Exception {

        Long id = fixture(
            "-status-reason", "Test", "Employee",
            "ACTIVE", false
        );

        for (String body : java.util.List.of(
            "{}",
            """
            {"status":"SUSPENDED","confirmed":true}
            """,
            """
            {"status":"SUSPENDED","reason":"abc","confirmed":true}
            """,
            """
            {"status":"SUSPENDED","reason":"Valid reason","confirmed":false}
            """,
            """
            {"status":"UNKNOWN","reason":"Valid reason","confirmed":true}
            """
        )) {
            assertEquals(400, profilePatch(
                BASE + "/" + id + "/status",
                adminToken, body, true
            ).getStatus());
        }

        assertEquals("ACTIVE", storedStatus(id));
    }

    // 10: ต้องมี CSRF Token
    @Test
    void statusChangeRequiresCsrf() throws Exception {

        Long id = fixture(
            "-status-csrf", "Test", "Employee",
            "ACTIVE", false
        );

        assertEquals(403, profilePatch(
            BASE + "/" + id + "/status",
            adminToken,
            statusBody("SUSPENDED"),
            false
        ).getStatus());
    }

    // 11: การเปลี่ยนสถานะต้องไม่ปลด Login Lock
    @Test
    void statusChangePreservesLoginLock() throws Exception {

        Long id = fixture(
            "-status-lock", "Test", "Employee",
            "ACTIVE", true
        );

        assertEquals(200, changeStatus(id, "SUSPENDED"));
        assertEquals(200, changeStatus(id, "ACTIVE"));

        assertEquals(5, jdbc.queryForObject("""
            select failed_attempts
            from public.user_login_security
            where user_id = ?
            """, Integer.class, id).intValue());

        assertNotNull(jdbc.queryForObject("""
            select locked_at
            from public.user_login_security
            where user_id = ?
            """, java.sql.Timestamp.class, id));
    }

    // 12: ตรวจสอบ Audit Log
    @Test
    void statusChangeCreatesAuditLog() throws Exception {

        Long id = fixture(
            "-status-audit", "Test", "Employee",
            "ACTIVE", false
        );

        assertEquals(200, changeStatus(id, "SUSPENDED"));

        String metadata = jdbc.queryForObject("""
            select cast(metadata as text)
            from public.audit_logs
            where module = 'M02'
              and event_type = 'EMPLOYEE_SUSPENDED'
              and entity_id = ?
              and outcome = 'SUCCESS'
            """, String.class, id.toString());

        var data = json.readTree(metadata);

        assertEquals("ACTIVE",
            data.get("previousStatus").asString());

        assertEquals("SUSPENDED",
            data.get("newStatus").asString());

        assertEquals("Account management request",
            data.get("reason").asString());
    }

    // สร้างห้องประชุมจำลองใน Test Transaction เท่านั้น
    private Long statusTestRoom() {

        Long building = jdbc.queryForObject("""
            insert into public.buildings (code, name)
            values (?, 'Test Building')
            returning id
            """, Long.class, prefix + "-building");

        Long floor = jdbc.queryForObject("""
            insert into public.floors (
                building_id, code, name
            )
            values (?, 'F1', 'Test Floor')
            returning id
            """, Long.class, building);

        return jdbc.queryForObject("""
            insert into public.meeting_rooms (
                floor_id, code, name, capacity
            )
            values (?, 'R1', 'Test Room', 10)
            returning id
            """, Long.class, floor);
    }

    // สร้างรายการจองจำลองโดยใช้เวลา Asia/Bangkok
    private Long statusTestBooking(
            Long user,
            Long room,
            java.time.LocalDate date,
            int hour,
            String status
    ) {

        var zone = java.time.ZoneId.of("Asia/Bangkok");

        var start = date.atTime(hour, 0)
                .atZone(zone).toInstant();

        var end = start.plusSeconds(1800);

        Long policy = jdbc.queryForObject("""
            select id from public.booking_quota_policies
            order by effective_from limit 1
            """, Long.class);

        return jdbc.queryForObject("""
            insert into public.bookings (
                user_id, room_id, quota_policy_id,
                booking_date, start_at, end_at,
                title, participant_count, status
            )
            values (?, ?, ?, ?, ?, ?, 'Test Booking', 2, ?)
            returning id
            """,
            Long.class,
            user, room, policy,
            java.sql.Date.valueOf(date),
            java.sql.Timestamp.from(start),
            java.sql.Timestamp.from(end),
            status
        );
    }

    private String storedBookingStatus(Long id) {
        return jdbc.queryForObject(
            "select status from public.bookings where id = ?",
            String.class, id
        );
    }

    // 13: Suspend ต้องรักษารายการจอง
    @Test
    void suspendPreservesFutureBookings() throws Exception {

        Long id = fixture(
            "-booking-suspend", "Test", "Employee",
            "ACTIVE", false
        );

        Long room = statusTestRoom();

        var tomorrow = java.time.LocalDate.now(
            java.time.ZoneId.of("Asia/Bangkok")
        ).plusDays(1);

        Long booking = statusTestBooking(
            id, room, tomorrow, 10, "CONFIRMED"
        );

        assertEquals(200, changeStatus(id, "SUSPENDED"));

        assertEquals("CONFIRMED",
            storedBookingStatus(booking));
    }

    // 14: Deactivate ยกเลิกเฉพาะรายการจองในอนาคต
    @Test
    void deactivateCancelsOnlyFutureBookings()
            throws Exception {

        Long id = fixture(
            "-bk-deactivate", "Test", "Employee",
            "ACTIVE", false
        );

        Long other = fixture(
            "-booking-other", "Other", "Employee",
            "ACTIVE", false
        );

        Long room = statusTestRoom();

        var today = java.time.LocalDate.now(
            java.time.ZoneId.of("Asia/Bangkok")
        );

        Long future = statusTestBooking(
            id, room, today.plusDays(1), 10, "CONFIRMED"
        );

        Long past = statusTestBooking(
            id, room, today.minusDays(1), 10, "COMPLETED"
        );

        Long otherBooking = statusTestBooking(
            other, room, today.plusDays(1), 11, "CONFIRMED"
        );

        assertEquals(200, changeStatus(id, "INACTIVE"));

        assertEquals("CANCELLED", storedBookingStatus(future));
        assertEquals("COMPLETED", storedBookingStatus(past));
        assertEquals("CONFIRMED", storedBookingStatus(otherBooking));

        assertEquals(1L, jdbc.queryForObject("""
            select count(*)
            from public.booking_history
            where booking_id = ?
              and action = 'AUTO_CANCELLED'
            """, Long.class, future).longValue());

        assertEquals(1L, jdbc.queryForObject("""
            select version from public.bookings where id = ?
            """, Long.class, future).longValue());

        // Reactivate ต้องไม่คืนรายการจองเดิม
        assertEquals(200, changeStatus(id, "ACTIVE"));
        assertEquals("CANCELLED", storedBookingStatus(future));
    }

    // 15: Cancel Pending ต้องเพิกถอน Activation Token
    @Test
    void cancelPendingRevokesActivationToken()
            throws Exception {

        Long id = fixture(
            "-cancel-token", "Test", "Pending",
            "PENDING_ACTIVATION", false
        );

        var generator =
            new com.bookedmr.backend.auth.security.SecureTokenGenerator();

        var token =
            new com.bookedmr.backend.auth.entity.AccountActivationToken(
                id,
                generator.hash(generator.generate()),
                com.bookedmr.backend.auth.enums
                    .ActivationTokenPurpose.INITIAL_INVITATION,
                null,
                Instant.now()
            );

        em.persist(token);
        em.flush();

        Long tokenId = token.getId();

        assertEquals(200, changeStatus(id, "INACTIVE"));

        assertNotNull(jdbc.queryForObject("""
            select revoked_at
            from public.account_activation_tokens
            where id = ?
            """, java.sql.Timestamp.class, tokenId));

        assertEquals(200,
            changeStatus(id, "PENDING_ACTIVATION"));

        assertNotNull(jdbc.queryForObject("""
            select revoked_at
            from public.account_activation_tokens
            where id = ?
            """, java.sql.Timestamp.class, tokenId));
    }


    // ==========================================
    // USR-06 Role & Account Unlock Management
    // ==========================================

    private org.springframework.mock.web.MockHttpServletResponse
            managementPost(
                String path,
                String token,
                String body,
                boolean includeCsrf
            ) throws Exception {

        var request = org.springframework.test.web.servlet.request
                .MockMvcRequestBuilders.post(path)
                .secure(true)
                .contentType("application/json")
                .content(body);

        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }

        if (includeCsrf) {
            var csrf = mvc.perform(
                get("/api/auth/csrf").secure(true)
            ).andReturn().getResponse();

            assertEquals(200, csrf.getStatus());

            request.cookie(
                csrf.getCookie("__Host-XSRF-TOKEN")
            );

            request.header(
                "X-XSRF-TOKEN",
                json.readTree(csrf.getContentAsByteArray())
                    .get("token").asString()
            );
        }

        var response = mvc.perform(request)
                .andReturn().getResponse();

        if (response.getStatus() < 300) {
            em.flush();
            em.clear();
        }

        return response;
    }

    private String promotionBody() {
        return """
            {
                "reason":"Assigned administrator duties",
                "confirmed":true
            }
            """;
    }

    private String unlockBody() {
        return """
            {"reason":"Employee identity verified"}
            """;
    }

    private int promoteUser(Long id) throws Exception {
        return managementPost(
            BASE + "/" + id + "/promote",
            adminToken, promotionBody(), true
        ).getStatus();
    }

    private String storedRole(Long id) {
        return jdbc.queryForObject(
            "select role from public.users where id = ?",
            String.class, id
        );
    }

    private int failedAttempts(Long id) {
        return jdbc.queryForObject("""
            select failed_attempts
            from public.user_login_security
            where user_id = ?
            """, Integer.class, id);
    }

    // 01: เลื่อนสิทธิ์ Employee ที่ ACTIVE
    @Test
    void promotesActiveEmployee() throws Exception {

        Long id = fixture(
            "-promote", "Test", "Employee", "ACTIVE", false
        );

        assertEquals(200, promoteUser(id));
        assertEquals("ADMIN", storedRole(id));
        assertEquals("ACTIVE", storedStatus(id));
    }

    // 02: รักษาข้อมูลบัญชีเดิม
    @Test
    void promotionPreservesIdentity() throws Exception {

        Long id = fixture(
            "-identity", "Test", "Employee", "ACTIVE", false
        );

        var before = jdbc.queryForMap("""
            select username, email, first_name, last_name,
                   password_hash, activated_at
            from public.users where id = ?
            """, id);

        assertEquals(200, promoteUser(id));

        var after = jdbc.queryForMap("""
            select username, email, first_name, last_name,
                   password_hash, activated_at
            from public.users where id = ?
            """, id);

        assertTrue(before.equals(after));
    }

    // 03: Session เดิมทุกอุปกรณ์ต้องถูกเพิกถอน
    @Test
    void promotionRevokesAllSessions() throws Exception {

        Long id = fixture(
            "-sessions", "Test", "Employee", "ACTIVE", false
        );

        String first = issueToken(id);
        String second = issueToken(id);

        assertEquals(200, promoteUser(id));

        assertEquals(401,
            profileGet("/api/users/me", first));

        assertEquals(401,
            profileGet("/api/users/me", second));

        assertEquals(0L, jdbc.queryForObject("""
            select count(*) from public.auth_sessions
            where user_id = ? and revoked_at is null
            """, Long.class, id).longValue());

        assertEquals(200,
            profileGet("/api/users/me", adminToken));

        // Session ใหม่ต้องได้รับสิทธิ์ ADMIN
        assertEquals(200,
            profileGet(BASE, issueToken(id)));
    }

    // 04: Audit Log ต้องมีเหตุผลและ Role ก่อน/หลัง
    @Test
    void promotionCreatesAuditLog() throws Exception {

        Long id = fixture(
            "-role-audit", "Test", "Employee", "ACTIVE", false
        );

        assertEquals(200, promoteUser(id));

        String metadata = jdbc.queryForObject("""
            select cast(metadata as text)
            from public.audit_logs
            where module = 'M02'
              and event_type = 'EMPLOYEE_PROMOTED'
              and entity_id = ?
              and outcome = 'SUCCESS'
            """, String.class, id.toString());

        var data = json.readTree(metadata);

        assertEquals("EMPLOYEE",
            data.get("previousRole").asString());

        assertEquals("ADMIN",
            data.get("newRole").asString());

        assertEquals("Assigned administrator duties",
            data.get("reason").asString());
    }

    // 05: ห้ามเลื่อนสิทธิ์บัญชีที่ไม่ ACTIVE
    @Test
    void rejectsPromotionForInactiveStatuses()
            throws Exception {

        int index = 0;

        for (String status : java.util.List.of(
                "PENDING_ACTIVATION",
                "SUSPENDED",
                "INACTIVE")) {

            Long id = fixture(
                "-role-" + index++,
                "Test", "Employee", status, false
            );

            assertEquals(409, promoteUser(id));
            assertEquals("EMPLOYEE", storedRole(id));
        }
    }

    // 06: ห้ามเลื่อนสิทธิ์บัญชีที่ติด Login Lock
    @Test
    void rejectsPromotionForLockedEmployee()
            throws Exception {

        Long id = fixture(
            "-role-lock", "Test", "Employee", "ACTIVE", true
        );

        assertEquals(409, promoteUser(id));
        assertEquals("EMPLOYEE", storedRole(id));
        assertEquals(5, failedAttempts(id));
    }

    // 07: ห้ามเลื่อนสิทธิ์ Admin ซ้ำ
    @Test
    void rejectsRepeatedPromotion() throws Exception {

        Long id = fixture(
            "-repeat", "Test", "Employee", "ACTIVE", false
        );

        assertEquals(200, promoteUser(id));
        assertEquals(409, promoteUser(id));
        assertEquals("ADMIN", storedRole(id));
    }

    // 08: ตรวจสอบสิทธิ์ CSRF เหตุผล และ Confirmation
    @Test
    void promotionRequiresAuthorizationAndValidation()
            throws Exception {

        Long id = fixture(
            "-role-auth", "Test", "Employee", "ACTIVE", false
        );

        String endpoint = BASE + "/" + id + "/promote";
        String employee = issueToken(id);

        assertEquals(403, managementPost(
            endpoint, employee, promotionBody(), true
        ).getStatus());

        assertEquals(401, managementPost(
            endpoint, null, promotionBody(), true
        ).getStatus());

        assertEquals(403, managementPost(
            endpoint, adminToken, promotionBody(), false
        ).getStatus());

        for (String body : java.util.List.of(
            "{}",
            """
            {"reason":"abc","confirmed":true}
            """,
            """
            {"reason":"Valid reason","confirmed":false}
            """,
            """
            {"reason":"Valid reason"}
            """
        )) {
            assertEquals(400, managementPost(
                endpoint, adminToken, body, true
            ).getStatus());
        }

        assertEquals("EMPLOYEE", storedRole(id));

        assertEquals(200,
            profileGet("/api/users/me", employee));
    }

    // 09: ปลดล็อกบัญชีที่ติด Login Lock
    @Test
    void unlocksLockedEmployeeWithReason()
            throws Exception {

        Long id = fixture(
            "-unlock", "Test", "Employee", "ACTIVE", true
        );

        assertEquals(204, managementPost(
            "/api/auth/admin/users/" + id + "/unlock",
            adminToken, unlockBody(), true
        ).getStatus());

        assertEquals(0, failedAttempts(id));

        assertNull(jdbc.queryForObject("""
            select locked_at
            from public.user_login_security
            where user_id = ?
            """, java.sql.Timestamp.class, id));

        assertNotNull(jdbc.queryForObject("""
            select last_unlocked_by
            from public.user_login_security
            where user_id = ?
            """, Long.class, id));

        assertEquals("ACTIVE", storedStatus(id));
        assertEquals("EMPLOYEE", storedRole(id));
    }

    // 10: Unlock ต้องมีเหตุผลที่ถูกต้อง
    @Test
    void unlockRequiresValidReason() throws Exception {

        Long id = fixture(
            "-unlock-r", "Test", "Employee", "ACTIVE", true
        );

        String endpoint =
            "/api/auth/admin/users/" + id + "/unlock";

        for (String body : java.util.List.of(
            "{}",
            """
            {"reason":null}
            """,
            """
            {"reason":"abc"}
            """,
            """
            {"reason":"     "}
            """,
            "{\"reason\":\"" + "a".repeat(501) + "\"}"
        )) {
            assertEquals(400, managementPost(
                endpoint, adminToken, body, true
            ).getStatus());
        }

        assertEquals(5, failedAttempts(id));
    }

    // 11: ห้าม Unlock บัญชีที่ไม่ได้ติด Lock
    @Test
    void rejectsUnlockForUnlockedEmployee()
            throws Exception {

        Long id = fixture(
            "-unlock-no", "Test", "Employee", "ACTIVE", false
        );

        assertEquals(409, managementPost(
            "/api/auth/admin/users/" + id + "/unlock",
            adminToken, unlockBody(), true
        ).getStatus());
    }

    // 12: Employee ไม่มีสิทธิ์ปลดล็อกบัญชี
    @Test
    void unlockRequiresAdminAndCsrf() throws Exception {

        Long id = fixture(
            "-unlock-a", "Test", "Employee", "ACTIVE", true
        );

        Long other = fixture(
            "-unlock-b", "Other", "Employee", "ACTIVE", false
        );

        String endpoint =
            "/api/auth/admin/users/" + id + "/unlock";

        assertEquals(403, managementPost(
            endpoint, issueToken(other), unlockBody(), true
        ).getStatus());

        assertEquals(403, managementPost(
            endpoint, adminToken, unlockBody(), false
        ).getStatus());

        assertEquals(5, failedAttempts(id));
    }

    // 13: บันทึกเหตุผลการ Unlock ใน Audit Log
    @Test
    void unlockCreatesManagementAuditLog()
            throws Exception {

        Long id = fixture(
            "-unlock-log", "Test", "Employee", "ACTIVE", true
        );

        assertEquals(204, managementPost(
            "/api/auth/admin/users/" + id + "/unlock",
            adminToken, unlockBody(), true
        ).getStatus());

        String metadata = jdbc.queryForObject("""
            select cast(metadata as text)
            from public.audit_logs
            where module = 'M02'
              and event_type = 'ADMIN_UNLOCK'
              and entity_id = ?
              and outcome = 'SUCCESS'
            """, String.class, id.toString());

        assertEquals("Employee identity verified",
            json.readTree(metadata).get("reason").asString());
    }

    // 14: สร้าง Admin โดยไม่ระบุเหตุผลไม่ได้
    @Test
    void adminInvitationRequiresReason()
            throws Exception {

        String username = prefix + "-admin";

        String body = """
            {
                "username":"%s",
                "email":"%s@example.org",
                "firstName":"Test",
                "lastName":"Administrator",
                "role":"ADMIN"
            }
            """.formatted(username, username);

        assertEquals(400, managementPost(
            "/api/auth/admin/invitations",
            adminToken, body, true
        ).getStatus());

        assertEquals(0L, jdbc.queryForObject("""
            select count(*) from public.users
            where username = ?
            """, Long.class, username).longValue());
    }

    // 15: Admin Invitation ต้องตรวจสอบความยาวเหตุผล
    @Test
    void adminInvitationRejectsShortReason()
            throws Exception {

        String username = prefix + "-newadmin";

        String body = """
            {
                "username":"%s",
                "email":"%s@example.org",
                "firstName":"Test",
                "lastName":"Administrator",
                "role":"ADMIN",
                "reason":"abc"
            }
            """.formatted(username, username);

        assertEquals(400, managementPost(
            "/api/auth/admin/invitations",
            adminToken, body, true
        ).getStatus());

        assertEquals(0L, jdbc.queryForObject("""
            select count(*) from public.users
            where username = ?
            """, Long.class, username).longValue());
    }


    // ==========================================
    // USR-06.6 Security & Activity History
    // ==========================================

    private org.springframework.mock.web.MockHttpServletResponse
            securityRead(String path, String token)
            throws Exception {

        var request = get(path).secure(true);

        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }

        return mvc.perform(request)
                .andReturn().getResponse();
    }

    private void historyFixture(
            Long userId,
            String module,
            String event,
            String outcome,
            String metadata
    ) {

        jdbc.update("""
            insert into public.audit_logs (
                actor_user_id, module, event_type,
                entity_type, entity_id, outcome,
                metadata, created_at
            )
            values (?, ?, ?, 'USER', ?, ?,
                    cast(? as jsonb), now())
            """,
            userId, module, event,
            userId.toString(), outcome, metadata
        );
    }

    // 01: User Detail มีข้อมูล Security
    @Test
    void detailIncludesSecurityInformation()
            throws Exception {

        Long id = fixture(
            "-sec-detail", "Test", "Employee", "ACTIVE", true
        );

        var response = securityRead(BASE + "/" + id, adminToken);

        assertEquals(200, response.getStatus());

        var data = json.readTree(response.getContentAsByteArray());

        assertTrue(data.get("locked").asBoolean());
        assertEquals(5,
            data.get("security").get("failedAttempts").asInt());

        assertFalse(data.get("security").get("lockedAt").isNull());
    }

    // 02: อ่านเวลา Login สำเร็จล่าสุด
    @Test
    void detailIncludesLastSuccessfulLogin()
            throws Exception {

        Long id = fixture(
            "-sec-login", "Test", "Employee", "ACTIVE", false
        );

        historyFixture(id, "M01", "LOGIN", "SUCCESS", null);

        var response = securityRead(BASE + "/" + id, adminToken);

        assertEquals(200, response.getStatus());

        var data = json.readTree(response.getContentAsByteArray());

        assertFalse(data.get("security")
                .get("lastSuccessfulLoginAt").isNull());
    }

    // 03: Login ที่ล้มเหลวไม่ใช่ Login สำเร็จล่าสุด
    @Test
    void failedLoginIsNotSuccessfulLogin()
            throws Exception {

        Long id = fixture(
            "-sec-fail", "Test", "Employee", "ACTIVE", false
        );

        historyFixture(id, "M01", "LOGIN", "FAILURE", null);

        var response = securityRead(BASE + "/" + id, adminToken);

        assertEquals(200, response.getStatus());

        assertTrue(json.readTree(response.getContentAsByteArray())
                .get("security")
                .get("lastSuccessfulLoginAt").isNull());
    }

    // 04: ประวัติไม่ปะปนกับบัญชีอื่น
    @Test
    void historyIsScopedToTargetUser() throws Exception {

        Long id = fixture(
            "-hist-one", "Test", "Employee", "ACTIVE", false
        );

        Long other = fixture(
            "-hist-two", "Other", "Employee", "ACTIVE", false
        );

        historyFixture(id, "M01", "LOGIN", "SUCCESS", null);
        historyFixture(other, "M01", "LOGIN", "SUCCESS", null);

        var response = securityRead(
            BASE + "/" + id + "/security-history",
            adminToken
        );

        assertEquals(200, response.getStatus());

        var data = json.readTree(response.getContentAsByteArray());

        assertEquals(1, data.get("totalElements").asInt());

        assertEquals(id.longValue(),
            data.get("content").get(0)
                .get("actorUserId").asLong());
    }

    // 05: แบ่งหน้าและเรียงข้อมูลล่าสุดก่อน
    @Test
    void securityHistorySupportsPagination()
            throws Exception {

        Long id = fixture(
            "-hist-page", "Test", "Employee", "ACTIVE", false
        );

        for (int i = 0; i < 12; i++) {
            historyFixture(id, "M01", "LOGIN", "SUCCESS", null);
        }

        String endpoint = BASE + "/" + id + "/security-history";

        var first = securityRead(
            endpoint + "?page=0&size=10", adminToken);

        var second = securityRead(
            endpoint + "?page=1&size=10", adminToken);

        assertEquals(200, first.getStatus());
        assertEquals(200, second.getStatus());

        var a = json.readTree(first.getContentAsByteArray());
        var b = json.readTree(second.getContentAsByteArray());

        assertEquals(12, a.get("totalElements").asInt());
        assertEquals(2, a.get("totalPages").asInt());
        assertEquals(10, a.get("content").size());
        assertEquals(2, b.get("content").size());

        assertTrue(
            a.get("content").get(9).get("id").asLong()
            > b.get("content").get(0).get("id").asLong()
        );
    }

    // 06: กรองตาม Event Type
    @Test
    void securityHistoryFiltersEventType()
            throws Exception {

        Long id = fixture(
            "-hist-filter", "Test", "Employee", "ACTIVE", false
        );

        historyFixture(id, "M01", "LOGIN", "SUCCESS", null);
        historyFixture(id, "M01", "LOGOUT", "SUCCESS", null);

        var response = securityRead(
            BASE + "/" + id + "/security-history?eventType=LOGIN",
            adminToken
        );

        assertEquals(200, response.getStatus());

        var data = json.readTree(response.getContentAsByteArray());

        assertEquals(1, data.get("totalElements").asInt());

        assertEquals("LOGIN",
            data.get("content").get(0)
                .get("eventType").asString());
    }

    // 07: ไม่ส่ง Raw Metadata ออกทาง API
    @Test
    void securityHistorySanitizesMetadata()
            throws Exception {

        Long id = fixture(
            "-hist-safe", "Test", "Employee", "ACTIVE", false
        );

        historyFixture(
            id, "M02", "EMPLOYEE_SUSPENDED", "SUCCESS",
            """
            {
                "reason":"Employee requested suspension",
                "passwordHash":"DO_NOT_EXPOSE_TEST_HASH",
                "token":"DO_NOT_EXPOSE_TEST_TOKEN"
            }
            """
        );

        var response = securityRead(
            BASE + "/" + id + "/security-history",
            adminToken
        );

        assertEquals(200, response.getStatus());

        String body = response.getContentAsString();

        assertFalse(body.contains("DO_NOT_EXPOSE"));
        assertFalse(body.contains("\"metadata\""));
        assertFalse(body.contains("\"passwordHash\""));

        var data = json.readTree(body);

        assertEquals("Employee requested suspension",
            data.get("content").get(0)
                .get("reason").asString());
    }

    // 08: Employee และ Guest อ่าน Security History ไม่ได้
    @Test
    void securityHistoryRequiresAdmin()
            throws Exception {

        Long id = fixture(
            "-hist-auth", "Test", "Employee", "ACTIVE", false
        );

        String endpoint = BASE + "/" + id + "/security-history";

        assertEquals(401,
            securityRead(endpoint, null).getStatus());

        assertEquals(403,
            securityRead(endpoint, issueToken(id)).getStatus());
    }

    // 09: ตรวจสอบ Pagination และ Filter ที่ไม่ถูกต้อง
    @Test
    void securityHistoryRejectsInvalidParameters()
            throws Exception {

        Long id = fixture(
            "-hist-param", "Test", "Employee", "ACTIVE", false
        );

        String endpoint = BASE + "/" + id + "/security-history";

        for (String query : java.util.List.of(
                "?page=-1",
                "?size=0",
                "?size=101",
                "?size=11",
                "?eventType=invalid-event"
        )) {
            assertEquals(400,
                securityRead(endpoint + query, adminToken)
                    .getStatus());
        }
    }

    // 10: บัญชีที่ไม่มีอยู่ต้องตอบ 404
    @Test
    void securityHistoryRejectsMissingUser()
            throws Exception {

        assertEquals(404, securityRead(
            BASE + "/" + Long.MAX_VALUE + "/security-history",
            adminToken
        ).getStatus());
    }


    // USR-09 GAP-03: real CSRF-protected public POST, not just a DB-field check.
    private void assertUsr09RevokedLink(String path, String raw) throws Exception {
        String body = "{\"token\":\"" + raw + "\",\"password\":\""
                + UUID.randomUUID() + "\"}";
        var response = managementPost(path, null, body, true);
        assertEquals(400, response.getStatus());
        assertEquals("INVALID_TOKEN",
                json.readTree(response.getContentAsByteArray()).get("error").asString());
    }

    private long usr09LiveSessions(Long id) {
        return jdbc.queryForObject("""
            select count(*) from public.auth_sessions
            where user_id = ? and revoked_at is null
            """, Long.class, id);
    }

    private long usr09HistoryCount(Long booking) {
        return jdbc.queryForObject("""
            select count(*) from public.booking_history
            where booking_id = ? and action = 'AUTO_CANCELLED'
            """, Long.class, booking);
    }

    // Join the already-active test transaction. Assert the SERVICE marked it
    // rollback-only BEFORE the test explicitly sets rollback-only / ends it.
    private void usr09ProveRollback(Long id, Long booking) {
        assertTrue(org.springframework.test.context.transaction.TestTransaction.isActive());
        var tx = new org.springframework.transaction.support.TransactionTemplate(usr09Manager);
        tx.executeWithoutResult(status -> {
            assertTrue(status.isRollbackOnly(), "Mutation failed without marking transaction rollback-only");
            status.setRollbackOnly();
        });
        var completed = new java.util.concurrent.atomic.AtomicInteger(-1);
        org.springframework.transaction.support.TransactionSynchronizationManager
            .registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
                @Override public void afterCompletion(int status) { completed.set(status); }
            });
        org.springframework.test.context.transaction.TestTransaction.flagForRollback();
        org.springframework.test.context.transaction.TestTransaction.end();
        assertEquals(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK,
                completed.get());
        // No fixture or side-effect was committed. Reads on a new guarded transaction.
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            assertEquals(0L, jdbc.queryForObject(
                "select count(*) from public.users where id = ?", Long.class, id).longValue());
            assertEquals(0L, jdbc.queryForObject(
                "select count(*) from public.auth_sessions where user_id = ?", Long.class, id).longValue());
            assertEquals(0L, jdbc.queryForObject("""
                select count(*) from public.audit_logs where module = 'M02'
                  and entity_type = 'USER' and entity_id = ?
                """, Long.class, id.toString()).longValue());
            if (booking != null) {
                assertEquals(0L, jdbc.queryForObject(
                    "select count(*) from public.bookings where id = ?", Long.class, booking).longValue());
                assertEquals(0L, usr09HistoryCount(booking));
            }
        });
    }

    @Test
    void usr09EmailMutationRollsBackWhenAuditAppendFails() throws Exception {
        Long id = fixture("-audfail", "Test", "Employee", "ACTIVE", false);
        String oldToken = issueToken(id);
        String oldEmail = storedEmail(id);
        String newEmail = prefix + "-audit-new@example.org";
        assertNotEquals(oldEmail, newEmail);
        assertEquals(200, profileGet("/api/users/me", oldToken));
        assertEquals(1L, usr09LiveSessions(id));

        var injected = new java.util.concurrent.atomic.AtomicBoolean(false);
        org.mockito.Mockito.doAnswer(invocation -> {
            // Flush actual changes first so the failure exercises real writes.
            em.flush();
            assertEquals(newEmail, storedEmail(id));
            assertEquals(0L, usr09LiveSessions(id));
            injected.set(true);
            throw new IllegalStateException("USR09 synthetic audit append failure");
        }).when(usr09Audits).append(org.mockito.ArgumentMatchers.any(
                com.bookedmr.backend.audit.entity.AuditLog.class));

        assertEquals(500, profilePatch(BASE + "/" + id + "/email", adminToken,
                emailBody(newEmail), true).getStatus());
        assertTrue(injected.get(), "Expected failure injection was not reached");
        usr09ProveRollback(id, null);
    }

    @Test
    void usr09DeactivationRollsBackWhenBookingCancellationFails() throws Exception {
        Long id = fixture("-bkfail", "Test", "Employee", "ACTIVE", false);
        String oldToken = issueToken(id);
        Long room = statusTestRoom();
        Long booking = statusTestBooking(id, room,
                java.time.LocalDate.now(java.time.ZoneId.of("Asia/Bangkok")).plusDays(1),
                10, "CONFIRMED");
        assertEquals("ACTIVE", storedStatus(id));
        assertEquals("CONFIRMED", storedBookingStatus(booking));
        assertEquals(0L, usr09HistoryCount(booking));
        assertEquals(200, profileGet("/api/users/me", oldToken));
        assertEquals(1L, usr09LiveSessions(id));

        var injected = new java.util.concurrent.atomic.AtomicBoolean(false);
        org.mockito.Mockito.doAnswer(invocation -> {
            // Execute the REAL cancellation and history insert, then fail.
            assertEquals(1, ((Number) invocation.callRealMethod()).intValue());
            em.flush();
            assertEquals("CANCELLED", storedBookingStatus(booking));
            assertEquals(1L, usr09HistoryCount(booking));
            assertEquals(0L, usr09LiveSessions(id));
            injected.set(true);
            throw new IllegalStateException("USR09 synthetic booking cancellation failure");
        }).when(usr09Bookings).cancelFutureBookings(
                org.mockito.ArgumentMatchers.eq(id),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(Instant.class));

        assertEquals(500, profilePatch(BASE + "/" + id + "/status", adminToken,
                statusBody("INACTIVE"), true).getStatus());
        assertTrue(injected.get(), "Expected failure injection was not reached");
        usr09ProveRollback(id, booking);
    }

    @Test
    void avatarIsPrivateAndRequiresCsrf() throws Exception {
        String path = "/api/users/me/avatar";
        assertEquals(401, mvc.perform(get(path).secure(true)).andReturn().getResponse().getStatus());
        String employee = issueToken(fixture("-avatar", "First", "Last", "ACTIVE", false));
        var image = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4, 4, 1), "png", image);
        var put = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(path)
                .secure(true).contentType("image/png").content(image.toByteArray())
                .header("Authorization", "Bearer " + employee);
        assertEquals(403, mvc.perform(put).andReturn().getResponse().getStatus());
        var csrf = mvc.perform(get("/api/auth/csrf").secure(true)).andReturn().getResponse();
        var cookie = csrf.getCookie("__Host-XSRF-TOKEN");
        var header = json.readTree(csrf.getContentAsByteArray()).get("token").asString();
        assertEquals(200, mvc.perform(put.cookie(cookie).header("X-XSRF-TOKEN", header))
                .andReturn().getResponse().getStatus());
        em.flush();
        em.clear();
        for (String bearer : new String[]{employee, adminToken}) {
            var result = mvc.perform(get(path).secure(true).header("Authorization", "Bearer " + bearer))
                    .andReturn().getResponse();
            assertEquals(200, result.getStatus());
            assertEquals("no-store", result.getHeader("Cache-Control"));
            assertEquals(bearer.equals(adminToken), json.readTree(result.getContentAsByteArray()).get("png").isNull());
        }
        var delete = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(path)
                .secure(true).header("Authorization", "Bearer " + employee)
                .cookie(cookie).header("X-XSRF-TOKEN", header);
        var removed = mvc.perform(delete).andReturn().getResponse();
        assertEquals(200, removed.getStatus());
        assertTrue(json.readTree(removed.getContentAsByteArray()).get("png").isNull());
    }
}
