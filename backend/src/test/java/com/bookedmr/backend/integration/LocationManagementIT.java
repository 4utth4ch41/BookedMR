package com.bookedmr.backend.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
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
import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@GuardedApplicationTest
@Transactional
class LocationManagementIT {

    @org.junit.jupiter.api.io.TempDir
    static java.nio.file.Path avatarDir;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add(
                "bookedmr.avatar.directory",
                () -> avatarDir.resolve("private").toString()
        );

        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        registry.add("bookedmr.security.jwt.key", () -> Base64.getEncoder().encodeToString(key));
        registry.add("bookedmr.security.email.allowed-domains", () -> "example.org");
    }

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired AuthSessionRepository sessions;
    @Autowired AccessTokens tokens;

    private final JsonMapper json = JsonMapper.builder().build();
    private MockMvc mvc;
    private String adminToken;
    private String employeeToken;
    private Long adminId;
    private Cookie csrfCookie;
    private String csrfHeader;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            return;
        }
        adminId = jdbc.queryForObject("""
                select id from public.users
                where role = 'ADMIN' and status = 'ACTIVE'
                order by id limit 1
                """, Long.class);
        adminToken = issueToken(adminId);

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Long employeeId = jdbc.queryForObject("""
                insert into public.users (username, email, first_name, last_name, role, status, activated_at, password_hash)
                select ?, ?, 'Emp', 'User', 'EMPLOYEE', 'ACTIVE', CURRENT_TIMESTAMP, password_hash
                from public.users where id = ?
                returning id
                """, Long.class, "emp_" + suffix, "emp_" + suffix + "@example.org", adminId);
        jdbc.update("""
                insert into public.user_login_security (
                    user_id, failed_attempts
                )
                values (?, 0)
                """, employeeId);

        employeeToken = issueToken(employeeId);

        var csrf = mvc.perform(get("/api/auth/csrf").secure(true)).andReturn().getResponse();
        csrfCookie = csrf.getCookie("__Host-XSRF-TOKEN");
        csrfHeader = json.readTree(csrf.getContentAsByteArray()).get("token").asString();
    }

    private String issueToken(Long userId) {
        var session = sessions.save(new AuthSession(userId, Instant.now()));
        em.flush();
        return tokens.issue(session).getTokenValue();
    }

    @Test
    void enforcesAdminAuthorizationAndCsrf() throws Exception {
        assertEquals(401, mvc.perform(get("/api/admin/buildings").secure(true))
                .andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/api/admin/buildings").secure(true)
                        .header("Authorization", "Bearer " + employeeToken))
                .andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(post("/api/admin/buildings").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"B-CSRF\",\"name\":\"Test\",\"displayOrder\":0}"))
                .andReturn().getResponse().getStatus());
    }

    @Test
    void enforcesCaseInsensitiveUniquenessHierarchyDeactivationAndAudit() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String codeA = "BLD_" + suffix + "_A";
        String codeB = "BLD_" + suffix + "_B";

        // Create Building A (lowercase input normalized to uppercase)
        var createdA = mvc.perform(post("/api/admin/buildings").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"  " + codeA.toLowerCase() + "  \",\"name\":\"Building A\",\"displayOrder\":1}"))
                .andReturn().getResponse();
        assertEquals(201, createdA.getStatus());
        JsonNode buildingA = json.readTree(createdA.getContentAsByteArray());
        long idA = buildingA.get("id").asLong();
        assertEquals(codeA, buildingA.get("code").asString());

        // Duplicate Building code (different case) -> 409 CONFLICT
        var dupBld = mvc.perform(post("/api/admin/buildings").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + codeA.toLowerCase() + "\",\"name\":\"Dup\",\"displayOrder\":2}"))
                .andReturn().getResponse();
        assertEquals(409, dupBld.getStatus());

        // Create Building B
        var createdB = mvc.perform(post("/api/admin/buildings").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + codeB + "\",\"name\":\"Building B\",\"displayOrder\":2}"))
                .andReturn().getResponse();
        assertEquals(201, createdB.getStatus());
        long idB = json.readTree(createdB.getContentAsByteArray()).get("id").asLong();

        // Same floor code allowed across different buildings, rejected in same building
        var floorA = mvc.perform(post("/api/admin/buildings/" + idA + "/floors").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"fl-01\",\"name\":\"Floor 1\",\"displayOrder\":1}"))
                .andReturn().getResponse();
        assertEquals(201, floorA.getStatus());
        long floorAId = json.readTree(floorA.getContentAsByteArray()).get("id").asLong();

        var floorADup = mvc.perform(post("/api/admin/buildings/" + idA + "/floors").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"FL-01\",\"name\":\"Floor 1 Dup\",\"displayOrder\":2}"))
                .andReturn().getResponse();
        assertEquals(409, floorADup.getStatus());

        var floorB = mvc.perform(post("/api/admin/buildings/" + idB + "/floors").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"FL-01\",\"name\":\"Floor 1 B\",\"displayOrder\":1}"))
                .andReturn().getResponse();
        assertEquals(201, floorB.getStatus());

        // Insert a room + future CONFIRMED booking under Building A / Floor A
        Long roomId = jdbc.queryForObject(
                "INSERT INTO meeting_rooms (floor_id, code, name, capacity) VALUES (?, 'RM-01', 'Room 1', 10) RETURNING id",
                Long.class, floorAId);
        Long policyId = jdbc.queryForObject("SELECT id FROM booking_quota_policies LIMIT 1", Long.class);
        ZoneId bkk = ZoneId.of("Asia/Bangkok");
        LocalDate tomorrow = LocalDate.now(bkk).plusDays(1);
        Instant startAt = tomorrow.atTime(10, 0).atZone(bkk).toInstant();
        Instant endAt = startAt.plus(60, ChronoUnit.MINUTES);
        jdbc.update("""
                INSERT INTO bookings (user_id, room_id, quota_policy_id, booking_date, start_at, end_at, title, participant_count, status)
                VALUES (?, ?, ?, ?, ?, ?, 'Meeting', 2, 'CONFIRMED')
                """, adminId, roomId, policyId, tomorrow,
                java.sql.Timestamp.from(startAt), java.sql.Timestamp.from(endAt));

        // Ongoing CONFIRMED booking (start_at <= now < end_at) in a second room under Floor A
        var nowBkk = Instant.now().atZone(bkk);
        int slotMinute = nowBkk.getMinute() < 30 ? 0 : 30;
        var ongoingStart = nowBkk.withMinute(slotMinute).withSecond(0).withNano(0);
        var ongoingEnd = ongoingStart.plusMinutes(30);
        int expectedActiveBookings = 1;
        if (ongoingStart.toLocalDate().equals(ongoingEnd.toLocalDate())) {
            Long ongoingRoomId = jdbc.queryForObject(
                    "INSERT INTO meeting_rooms (floor_id, code, name, capacity) VALUES (?, 'RM-02', 'Room 2', 10) RETURNING id",
                    Long.class, floorAId);
            jdbc.update("""
                    INSERT INTO bookings (user_id, room_id, quota_policy_id, booking_date, start_at, end_at, title, participant_count, status)
                    VALUES (?, ?, ?, ?, ?, ?, 'Ongoing Meeting', 2, 'CONFIRMED')
                    """, adminId, ongoingRoomId, policyId, ongoingStart.toLocalDate(),
                    java.sql.Timestamp.from(ongoingStart.toInstant()), java.sql.Timestamp.from(ongoingEnd.toInstant()));
            expectedActiveBookings = 2;
        }

        // Deactivating Building A & Floor A must be blocked (409 LOCATION_HAS_ACTIVE_BOOKINGS) with no deactivate audit
        var blockBld = mvc.perform(patch("/api/admin/buildings/" + idA + "/status").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\",\"reason\":\"Renovation test\",\"confirmed\":true}"))
                .andReturn().getResponse();
        assertEquals(409, blockBld.getStatus());
        assertEquals("LOCATION_HAS_ACTIVE_BOOKINGS", json.readTree(blockBld.getContentAsByteArray()).get("errorCode").asString());
        assertEquals(expectedActiveBookings, json.readTree(blockBld.getContentAsByteArray()).get("activeBookingCount").asInt());

        var blockFloor = mvc.perform(patch("/api/admin/floors/" + floorAId + "/status").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\",\"reason\":\"Floor maintenance\",\"confirmed\":true}"))
                .andReturn().getResponse();
        assertEquals(409, blockFloor.getStatus());
        assertEquals("LOCATION_HAS_ACTIVE_BOOKINGS", json.readTree(blockFloor.getContentAsByteArray()).get("errorCode").asString());
        assertEquals(expectedActiveBookings, json.readTree(blockFloor.getContentAsByteArray()).get("activeBookingCount").asInt());

        Integer failedDeactivateAudits = jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_logs
                WHERE module = 'M03'
                  AND event_type IN ('BUILDING_DEACTIVATED', 'FLOOR_DEACTIVATED')
                  AND entity_id IN (?, ?)
                """, Integer.class, String.valueOf(idA), String.valueOf(floorAId));
        assertEquals(0, failedDeactivateAudits);

        // Building B has no bookings -> deactivate succeeds, child floor keeps stored ACTIVE but effective INACTIVE
        var deactivateB = mvc.perform(patch("/api/admin/buildings/" + idB + "/status").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\",\"reason\":\"Maintenance work\",\"confirmed\":true}"))
                .andReturn().getResponse();
        assertEquals(200, deactivateB.getStatus());
        em.flush();
        em.clear();

        // DB-level CI uniqueness blocks reuse even for INACTIVE Building/Floor via raw SQL (savepoint preserves tx)
        jdbc.execute("SAVEPOINT ci_dup_check");
        assertThrows(org.springframework.dao.DuplicateKeyException.class, () ->
                jdbc.update("INSERT INTO buildings (code, name, display_order) VALUES (?, 'Raw Dup', 0)",
                        codeB.toLowerCase()));
        jdbc.execute("ROLLBACK TO SAVEPOINT ci_dup_check");
        assertThrows(org.springframework.dao.DuplicateKeyException.class, () ->
                jdbc.update("INSERT INTO floors (building_id, code, name, display_order) VALUES (?, 'fl-01', 'Raw Dup', 0)",
                        idB));
        jdbc.execute("ROLLBACK TO SAVEPOINT ci_dup_check");
        jdbc.execute("RELEASE SAVEPOINT ci_dup_check");

        var floorsB = mvc.perform(get("/api/admin/buildings/" + idB + "/floors").secure(true)
                        .header("Authorization", "Bearer " + adminToken))
                .andReturn().getResponse();
        assertEquals(200, floorsB.getStatus());
        JsonNode childFloor = json.readTree(floorsB.getContentAsByteArray()).get(0);
        assertEquals("ACTIVE", childFloor.get("status").asString());
        assertEquals("INACTIVE", childFloor.get("effectiveStatus").asString());
        assertEquals("BUILDING_INACTIVE", childFloor.get("unavailableReason").asString());

        // Reactivate Building B -> child floor effective status returns to ACTIVE
        var reactivateB = mvc.perform(patch("/api/admin/buildings/" + idB + "/status").secure(true)
                        .header("Authorization", "Bearer " + adminToken)
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\",\"reason\":\"Maintenance complete\",\"confirmed\":true}"))
                .andReturn().getResponse();
        assertEquals(200, reactivateB.getStatus());
        em.flush();
        em.clear();

        var floorsBAfter = mvc.perform(get("/api/admin/buildings/" + idB + "/floors").secure(true)
                        .header("Authorization", "Bearer " + adminToken))
                .andReturn().getResponse();
        JsonNode restoredFloor = json.readTree(floorsBAfter.getContentAsByteArray()).get(0);
        assertEquals("ACTIVE", restoredFloor.get("status").asString());
        assertEquals("ACTIVE", restoredFloor.get("effectiveStatus").asString());
        assertTrue(restoredFloor.get("unavailableReason").isNull());

        // Audit M03 recorded atomically for create, deactivate, and reactivate
        Integer auditCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE module = 'M03' AND entity_id = ?",
                Integer.class, String.valueOf(idB));
        assertTrue(auditCount != null && auditCount >= 3);
    }

    @Test
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void readEndpointsSucceedWithoutEnclosingWriteTransaction() throws Exception {
        // Use the pre-existing test admin session without an enclosing writable test transaction,
        // matching production HTTP boundaries where @Transactional(readOnly = true) would fail
        // on SELECT ... FOR NO KEY UPDATE inside AdminAccess.lock().
        Long seededAdminId = jdbc.queryForObject(
                "select id from public.users where role = 'ADMIN' and status = 'ACTIVE' order by id limit 1",
                Long.class);
        var session = sessions.save(new AuthSession(seededAdminId, Instant.now()));
        try {
            String bearer = tokens.issue(session).getTokenValue();
            var listBld = mvc.perform(get("/api/admin/buildings").secure(true)
                            .header("Authorization", "Bearer " + bearer))
                    .andReturn().getResponse();
            assertEquals(200, listBld.getStatus());

            var notFoundDetail = mvc.perform(get("/api/admin/buildings/999999999").secure(true)
                            .header("Authorization", "Bearer " + bearer))
                    .andReturn().getResponse();
            assertEquals(404, notFoundDetail.getStatus());

            var notFoundFloors = mvc.perform(get("/api/admin/buildings/999999999/floors").secure(true)
                            .header("Authorization", "Bearer " + bearer))
                    .andReturn().getResponse();
            assertEquals(404, notFoundFloors.getStatus());
        } finally {
            jdbc.update("delete from public.auth_sessions where id = ?", session.getId());
        }
    }
}
