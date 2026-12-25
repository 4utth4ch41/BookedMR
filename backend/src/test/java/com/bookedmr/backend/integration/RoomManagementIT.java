package com.bookedmr.backend.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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
class RoomManagementIT {

    private static final String BASE = "/api/admin/rooms";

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

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired AuthSessionRepository sessions;
    @Autowired AccessTokens tokens;

    private final JsonMapper json = JsonMapper.builder().build();

    private MockMvc mvc;
    private String adminToken;
    private String employeeToken;
    private Cookie csrfCookie;
    private String csrfHeader;

    private Long adminId;
    private Long buildingId;
    private Long floorId;
    private Long targetFloorId;
    private String suffix;

    @BeforeEach
    void setup() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        suffix = UUID.randomUUID().toString()
                .substring(0, 8).toUpperCase(java.util.Locale.ROOT);

        adminId = jdbc.queryForObject("""
                SELECT id FROM users
                WHERE role = 'ADMIN' AND status = 'ACTIVE'
                ORDER BY id LIMIT 1
                """, Long.class);

        adminToken = issueToken(adminId);

        Long employeeId = jdbc.queryForObject("""
                INSERT INTO users (
                    username, email, first_name, last_name,
                    role, status, activated_at, password_hash
                )
                SELECT ?, ?, 'Room', 'Tester',
                       'EMPLOYEE', 'ACTIVE',
                       CURRENT_TIMESTAMP, password_hash
                FROM users WHERE id = ?
                RETURNING id
                """,
                Long.class,
                "room_" + suffix.toLowerCase(java.util.Locale.ROOT),
                "room_" + suffix + "@example.org",
                adminId
        );

        // สร้างข้อมูล Login Security ให้ครบเหมือนบัญชีจริง
        jdbc.update("""
                INSERT INTO user_login_security (
                    user_id, failed_attempts
                )
                VALUES (?, 0)
                """, employeeId);

        employeeToken = issueToken(employeeId);

        var csrf = mvc.perform(
                get("/api/auth/csrf").secure(true)
        ).andReturn().getResponse();

        assertEquals(200, csrf.getStatus());

        csrfCookie = csrf.getCookie("__Host-XSRF-TOKEN");
        assertNotNull(csrfCookie);

        csrfHeader = json.readTree(
                csrf.getContentAsByteArray()
        ).get("token").asString();

        buildingId = jdbc.queryForObject("""
                INSERT INTO buildings (code, name, status)
                VALUES (?, 'Room Test Building', 'ACTIVE')
                RETURNING id
                """, Long.class, "B-" + suffix);

        floorId = jdbc.queryForObject("""
                INSERT INTO floors (
                    building_id, code, name, status
                )
                VALUES (?, 'F1', 'First Floor', 'ACTIVE')
                RETURNING id
                """, Long.class, buildingId);

        targetFloorId = jdbc.queryForObject("""
                INSERT INTO floors (
                    building_id, code, name, status
                )
                VALUES (?, 'F2', 'Second Floor', 'ACTIVE')
                RETURNING id
                """, Long.class, buildingId);
    }

    private String issueToken(Long userId) {
        var session = sessions.save(
                new AuthSession(userId, Instant.now())
        );
        em.flush();

        return tokens.issue(session).getTokenValue();
    }

    private JsonNode request(
            MockHttpServletRequestBuilder builder,
            Object body,
            int expected
    ) throws Exception {

        builder.secure(true)
                .header("Authorization", "Bearer " + adminToken)
                .cookie(csrfCookie)
                .header("X-XSRF-TOKEN", csrfHeader);

        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(body));
        }

        var response = mvc.perform(builder)
                .andReturn().getResponse();

        assertEquals(
                expected,
                response.getStatus(),
                response.getContentAsString()
        );

        em.clear();

        return json.readTree(response.getContentAsByteArray());
    }

    private Map<String, Object> roomBody(
            String code, int capacity
    ) {
        return Map.of(
                "buildingId", buildingId,
                "floorId", floorId,
                "code", code,
                "name", "Room " + suffix,
                "capacity", capacity,
                "description", "Integration test",
                "displayOrder", 0
        );
    }

    private JsonNode createRoom() throws Exception {
        return request(
                post(BASE),
                roomBody("R-" + suffix, 10),
                201
        );
    }

    private void configureHours(long roomId) {
        jdbc.update("""
                INSERT INTO room_operating_hours (
                    room_id, day_of_week,
                    open_time, close_time, is_closed
                )
                VALUES (?, 1, TIME '08:00', TIME '17:00', FALSE)
                """, roomId);
    }

    private JsonNode changeStatus(
            long id, String status, int expected
    ) throws Exception {
        return request(
                patch(BASE + "/" + id + "/status"),
                Map.of(
                        "status", status,
                        "reason", "Integration test reason",
                        "confirmed", true
                ),
                expected
        );
    }

    // 1. ตรวจสอบสิทธิ์และ CSRF
    @Test
    void enforcesAdminAuthorizationAndCsrf() throws Exception {
        assertEquals(401,
                mvc.perform(get(BASE).secure(true))
                        .andReturn().getResponse().getStatus());

        assertEquals(403,
                mvc.perform(get(BASE).secure(true)
                        .header("Authorization",
                                "Bearer " + employeeToken))
                        .andReturn().getResponse().getStatus());

        assertEquals(403,
                mvc.perform(post(BASE).secure(true)
                        .header("Authorization",
                                "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(
                                roomBody("R-" + suffix, 10))))
                        .andReturn().getResponse().getStatus());
    }

    // 2. สร้างห้องและตรวจสอบสถานะเริ่มต้น
    @Test
    void createsInactiveRoomAndAudit() throws Exception {
        var room = createRoom();

        long id = room.get("id").asLong();

        assertTrue(id > 0);
        assertEquals("INACTIVE", room.get("status").asString());
        assertEquals("INACTIVE",
                room.get("effectiveStatus").asString());
        assertEquals("ROOM_INACTIVE",
                room.get("unavailableReason").asString());
        assertEquals(10, room.get("capacity").asInt());
        assertFalse(room.get("hasImage").asBoolean());

        assertEquals("INACTIVE", jdbc.queryForObject("""
                SELECT status FROM meeting_rooms WHERE id = ?
                """, String.class, id));

        assertEquals(1L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_logs
                WHERE module = 'M04'
                  AND event_type = 'ROOM_CREATED'
                  AND entity_id = ?
                  AND outcome = 'SUCCESS'
                """, Long.class, Long.toString(id)));
    }

    // 3. ค้นหา กรอง แบ่งหน้า และดูรายละเอียด
    @Test
    void listsAndReadsRooms() throws Exception {
        var created = createRoom();
        long id = created.get("id").asLong();

        var result = request(
                get(BASE)
                        .param("q", suffix)
                        .param("buildingId", buildingId.toString())
                        .param("floorId", floorId.toString())
                        .param("status", "INACTIVE")
                        .param("minCapacity", "10")
                        .param("page", "0")
                        .param("size", "10"),
                null, 200
        );

        assertEquals(1, result.get("totalElements").asLong());
        assertEquals(id,
                result.get("content").get(0).get("id").asLong());

        var detail = request(
                get(BASE + "/" + id), null, 200
        );

        assertEquals(id, detail.get("id").asLong());
    }

    // 4. รหัสซ้ำแม้ห้องเดิมจะ INACTIVE
    @Test
    void rejectsDuplicateCodeIgnoringCase() throws Exception {
        createRoom();

        var error = request(
                post(BASE),
                roomBody("r-" + suffix.toLowerCase(
                        java.util.Locale.ROOT), 20),
                409
        );

        assertEquals("ROOM_CODE_CONFLICT",
                error.get("errorCode").asString());
    }

    // 5. ตรวจสอบความจุไม่ถูกต้อง
    @Test
    void rejectsInvalidCapacity() throws Exception {
        var error = request(
                post(BASE),
                roomBody("R-" + suffix, 0),
                400
        );

        assertEquals("INVALID_INPUT",
                error.get("errorCode").asString());
    }

    // 6. แก้ไขรายละเอียดห้อง
    @Test
    void updatesRoomDetails() throws Exception {
        long id = createRoom().get("id").asLong();

        var updated = request(
                patch(BASE + "/" + id),
                Map.of(
                        "code", "NEW-" + suffix,
                        "name", "Updated Room",
                        "capacity", 25,
                        "description", "Updated description",
                        "displayOrder", 3
                ),
                200
        );

        assertEquals("Updated Room",
                updated.get("name").asString());
        assertEquals(25, updated.get("capacity").asInt());
        assertEquals(3, updated.get("displayOrder").asInt());
        assertEquals("INACTIVE",
                updated.get("status").asString());
    }

    // 7. ไม่มีเวลาให้บริการ ต้องเปิดห้องไม่ได้
    @Test
    void rejectsActivationWithoutOperatingHours() throws Exception {
        long id = createRoom().get("id").asLong();

        jdbc.update("""
                INSERT INTO room_operating_hours (
                    room_id, day_of_week, is_closed
                )
                SELECT ?, day, TRUE
                FROM generate_series(1, 7) AS day
                """, id);

        var error = changeStatus(id, "ACTIVE", 409);

        assertEquals("ROOM_HAS_NO_OPERATING_HOURS",
                error.get("errorCode").asString());
    }

    // 8. เปิดและปิดใช้งานห้อง
    @Test
    void activatesAndDeactivatesRoom() throws Exception {
        long id = createRoom().get("id").asLong();

        configureHours(id);

        var active = changeStatus(id, "ACTIVE", 200);

        assertEquals("ACTIVE", active.get("status").asString());
        assertEquals("ACTIVE",
                active.get("effectiveStatus").asString());

        var inactive = changeStatus(id, "INACTIVE", 200);

        assertEquals("INACTIVE",
                inactive.get("status").asString());
    }

    // 9. อาคารปิดใช้งาน ต้องเปิดห้องไม่ได้
    @Test
    void rejectsActivationUnderInactiveBuilding() throws Exception {
        long id = createRoom().get("id").asLong();

        configureHours(id);

        jdbc.update("""
                UPDATE buildings SET status = 'INACTIVE'
                WHERE id = ?
                """, buildingId);

        var error = changeStatus(id, "ACTIVE", 409);

        assertEquals("BUILDING_INACTIVE",
                error.get("errorCode").asString());
    }

    // 10. ย้ายห้องที่ยังไม่เคยถูกจอง
    @Test
    void relocatesInactiveRoom() throws Exception {
        var created = createRoom();
        long id = created.get("id").asLong();

        var moved = request(
                post(BASE + "/" + id + "/relocate"),
                Map.of(
                        "buildingId", buildingId,
                        "floorId", targetFloorId,
                        "reason", "Relocate test room",
                        "confirmed", true
                ),
                200
        );

        assertEquals(id, moved.get("id").asLong());
        assertEquals(targetFloorId.longValue(),
                moved.get("floorId").asLong());
        assertEquals(created.get("code").asString(),
                moved.get("code").asString());
    }

    // 11. ห้ามย้ายห้องที่เปิดใช้งาน
    @Test
    void rejectsRelocationOfActiveRoom() throws Exception {
        long id = createRoom().get("id").asLong();

        configureHours(id);
        changeStatus(id, "ACTIVE", 200);

        var error = request(
                post(BASE + "/" + id + "/relocate"),
                Map.of(
                        "buildingId", buildingId,
                        "floorId", targetFloorId,
                        "reason", "Relocate test room",
                        "confirmed", true
                ),
                409
        );

        assertEquals("ROOM_MUST_BE_INACTIVE",
                error.get("errorCode").asString());
    }

    // 12. เปลี่ยนสถานะโดยไม่ยืนยัน
    @Test
    void requiresStatusConfirmation() throws Exception {
        long id = createRoom().get("id").asLong();

        var error = request(
                patch(BASE + "/" + id + "/status"),
                Map.of(
                        "status", "ACTIVE",
                        "reason", "Integration test",
                        "confirmed", false
                ),
                400
        );

        assertEquals("INVALID_INPUT",
                error.get("errorCode").asString());
    }

    // สร้างรายการจองจำลองใน Test Transaction เท่านั้น
    private long bookingFixture(
            long roomId,
            java.time.ZonedDateTime start,
            java.time.ZonedDateTime end,
            int participants,
            String status
    ) {
        Long policyId = jdbc.queryForObject("""
                SELECT id FROM booking_quota_policies
                WHERE effective_from <= ?
                ORDER BY effective_from DESC
                LIMIT 1
                """,
                Long.class,
                java.sql.Date.valueOf(start.toLocalDate()));

        return jdbc.queryForObject("""
                INSERT INTO bookings (
                    user_id, room_id, quota_policy_id,
                    booking_date, start_at, end_at,
                    title, participant_count, status
                )
                VALUES (?, ?, ?, ?, ?, ?, 'Room Test Booking', ?, ?)
                RETURNING id
                """,
                Long.class,
                adminId,
                roomId,
                policyId,
                java.sql.Date.valueOf(start.toLocalDate()),
                java.sql.Timestamp.from(start.toInstant()),
                java.sql.Timestamp.from(end.toInstant()),
                participants,
                status
        );
    }

    private java.time.ZonedDateTime tomorrowAtNine() {
        return java.time.LocalDate.now(
                java.time.ZoneId.of("Asia/Bangkok"))
                .plusDays(1)
                .atTime(9, 0)
                .atZone(java.time.ZoneId.of("Asia/Bangkok"));
    }

    private long createActiveRoom() throws Exception {
        long id = createRoom().get("id").asLong();
        configureHours(id);
        changeStatus(id, "ACTIVE", 200);
        return id;
    }

    private JsonNode updateCapacity(
            long id, int capacity, int expected
    ) throws Exception {
        return request(
                patch(BASE + "/" + id),
                Map.of(
                        "code", "R-" + suffix,
                        "name", "Room " + suffix,
                        "capacity", capacity,
                        "description", "Capacity test",
                        "displayOrder", 0
                ),
                expected
        );
    }

    private void assertStoredStatus(
            long id, String expected
    ) {
        assertEquals(expected, jdbc.queryForObject("""
                SELECT status FROM meeting_rooms
                WHERE id = ?
                """, String.class, id));
    }

    // RM-013: ห้ามปิดห้องที่มีรายการจองในอนาคต
    @Test
    void rejectsDeactivationWithFutureBooking() throws Exception {
        long id = createActiveRoom();

        var start = tomorrowAtNine();

        long bookingId = bookingFixture(
                id, start, start.plusHours(1),
                8, "CONFIRMED"
        );

        var error = changeStatus(id, "INACTIVE", 409);

        assertEquals("ROOM_HAS_ACTIVE_BOOKINGS",
                error.get("errorCode").asString());

        assertEquals(1,
                error.get("activeBookingCount").asLong());

        assertStoredStatus(id, "ACTIVE");

        assertEquals("CONFIRMED", jdbc.queryForObject("""
                SELECT status FROM bookings WHERE id = ?
                """, String.class, bookingId));

        assertEquals(0L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_logs
                WHERE module = 'M04'
                  AND event_type = 'ROOM_DEACTIVATED'
                  AND entity_id = ?
                  AND outcome = 'SUCCESS'
                """, Long.class, Long.toString(id)));
    }

    // RM-014: ห้ามปิดห้องที่กำลังถูกใช้งาน
    @Test
    void rejectsDeactivationWithOngoingBooking() throws Exception {
        long id = createActiveRoom();

        var now = java.time.ZonedDateTime.now(
                java.time.ZoneId.of("Asia/Bangkok"));

        var start = now.withMinute(
                now.getMinute() < 30 ? 0 : 30
        ).withSecond(0).withNano(0);

        var end = start.plusMinutes(30);

        // Schema ไม่อนุญาตรายการจองข้ามวัน
        org.junit.jupiter.api.Assumptions.assumeTrue(
                start.toLocalDate().equals(end.toLocalDate()),
                "Cannot create same-day ongoing slot at 23:30"
        );

        bookingFixture(id, start, end, 5, "CONFIRMED");

        var error = changeStatus(id, "INACTIVE", 409);

        assertEquals("ROOM_HAS_ACTIVE_BOOKINGS",
                error.get("errorCode").asString());

        assertEquals(1,
                error.get("activeBookingCount").asLong());

        assertStoredStatus(id, "ACTIVE");
    }

    // RM-015: ห้ามลดความจุต่ำกว่าจำนวนผู้เข้าประชุม
    @Test
    void rejectsCapacityReductionWithBookingConflict() throws Exception {
        long id = createActiveRoom();

        var start = tomorrowAtNine();

        bookingFixture(
                id, start, start.plusHours(1),
                8, "CONFIRMED"
        );

        var error = updateCapacity(id, 5, 409);

        assertEquals("ROOM_CAPACITY_CONFLICT",
                error.get("errorCode").asString());

        assertEquals(1,
                error.get("activeBookingCount").asLong());

        assertEquals(10, jdbc.queryForObject("""
                SELECT capacity FROM meeting_rooms
                WHERE id = ?
                """, Integer.class, id).intValue());
    }

    // RM-016: ลดความจุได้เมื่อไม่กระทบรายการจอง
    @Test
    void allowsCapacityReductionWithoutBookingConflict() throws Exception {
        long id = createActiveRoom();

        var start = tomorrowAtNine();

        bookingFixture(
                id, start, start.plusHours(1),
                8, "CONFIRMED"
        );

        var updated = updateCapacity(id, 8, 200);

        assertEquals(8, updated.get("capacity").asInt());

        assertEquals(8, jdbc.queryForObject("""
                SELECT capacity FROM meeting_rooms
                WHERE id = ?
                """, Integer.class, id).intValue());
    }

    // RM-017: ห้ามย้ายห้องที่มีประวัติการจอง
    @Test
    void rejectsRelocationWithBookingHistory() throws Exception {
        long id = createActiveRoom();

        var start = java.time.LocalDate.now(
                java.time.ZoneId.of("Asia/Bangkok"))
                .minusDays(1)
                .atTime(9, 0)
                .atZone(java.time.ZoneId.of("Asia/Bangkok"));

        bookingFixture(
                id, start, start.plusHours(1),
                5, "COMPLETED"
        );

        changeStatus(id, "INACTIVE", 200);

        var error = request(
                post(BASE + "/" + id + "/relocate"),
                Map.of(
                        "buildingId", buildingId,
                        "floorId", targetFloorId,
                        "reason", "Relocate test room",
                        "confirmed", true
                ),
                409
        );

        assertEquals("ROOM_HAS_BOOKING_HISTORY",
                error.get("errorCode").asString());

        assertEquals(floorId, jdbc.queryForObject("""
                SELECT floor_id FROM meeting_rooms
                WHERE id = ?
                """, Long.class, id));
    }

    // RM-018: ห้ามเปิดห้องภายใต้ชั้นที่ปิดใช้งาน
    @Test
    void rejectsActivationUnderInactiveFloor() throws Exception {
        long id = createRoom().get("id").asLong();

        configureHours(id);

        jdbc.update("""
                UPDATE floors SET status = 'INACTIVE'
                WHERE id = ?
                """, floorId);

        var error = changeStatus(id, "ACTIVE", 409);

        assertEquals("FLOOR_INACTIVE",
                error.get("errorCode").asString());

        assertStoredStatus(id, "INACTIVE");
    }

    // RM-019: สถานะอาคารส่งผลต่อ Effective Status
    @Test
    void inheritsInactiveBuildingStatus() throws Exception {
        long id = createActiveRoom();

        jdbc.update("""
                UPDATE buildings SET status = 'INACTIVE'
                WHERE id = ?
                """, buildingId);

        var detail = request(
                get(BASE + "/" + id), null, 200
        );

        assertEquals("ACTIVE",
                detail.get("status").asString());

        assertEquals("INACTIVE",
                detail.get("effectiveStatus").asString());

        assertEquals("BUILDING_INACTIVE",
                detail.get("unavailableReason").asString());

        assertStoredStatus(id, "ACTIVE");

        jdbc.update("""
                UPDATE buildings SET status = 'ACTIVE'
                WHERE id = ?
                """, buildingId);

        var restored = request(
                get(BASE + "/" + id), null, 200
        );

        assertEquals("ACTIVE",
                restored.get("effectiveStatus").asString());
    }

    // RM-020: สถานะชั้นส่งผลต่อ Effective Status
    @Test
    void inheritsInactiveFloorStatus() throws Exception {
        long id = createActiveRoom();

        jdbc.update("""
                UPDATE floors SET status = 'INACTIVE'
                WHERE id = ?
                """, floorId);

        var detail = request(
                get(BASE + "/" + id), null, 200
        );

        assertEquals("ACTIVE",
                detail.get("status").asString());

        assertEquals("INACTIVE",
                detail.get("effectiveStatus").asString());

        assertEquals("FLOOR_INACTIVE",
                detail.get("unavailableReason").asString());

        assertStoredStatus(id, "ACTIVE");

        jdbc.update("""
                UPDATE floors SET status = 'ACTIVE'
                WHERE id = ?
                """, floorId);

        var restored = request(
                get(BASE + "/" + id), null, 200
        );

        assertEquals("ACTIVE",
                restored.get("effectiveStatus").asString());
    }

}
