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
class OperatingScheduleIT {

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


    private static final String GLOBAL =
            "/api/admin/operating-hours";

    private long room() {

        return jdbc.queryForObject("""
                INSERT INTO meeting_rooms (
                    floor_id, code, name, capacity, status
                )
                VALUES (?, ?, 'Schedule Test Room', 10, 'INACTIVE')
                RETURNING id
                """,
                Long.class,
                floorId,
                "SCH-" + UUID.randomUUID()
                        .toString().substring(0, 8)
                        .toUpperCase(java.util.Locale.ROOT)
        );
    }

    private String hours(long roomId) {
        return BASE + "/" + roomId + "/operating-hours";
    }

    private String maintenance(long roomId) {
        return BASE + "/" + roomId + "/maintenance";
    }

    private Map<String, Object> open(
            String start, String end
    ) {
        return Map.of(
                "openTime", start,
                "closeTime", end,
                "closed", false
        );
    }

    private Map<String, Object> closed() {
        return Map.of("closed", true);
    }

    private Instant future() {

        return Instant.now()
                .plus(3, java.time.temporal.ChronoUnit.DAYS)
                .atZone(java.time.ZoneId.of("Asia/Bangkok"))
                .toLocalDate()
                .atTime(9, 0)
                .atZone(java.time.ZoneId.of("Asia/Bangkok"))
                .toInstant();
    }

    private Map<String, Object> period(
            Instant start,
            Instant end
    ) {
        return Map.of(
                "startAt", start.toString(),
                "endAt", end.toString(),
                "reason", "Scheduled maintenance test"
        );
    }

    private JsonNode createMaintenance(long roomId)
            throws Exception {

        Instant start = future();

        return request(
                post(maintenance(roomId)),
                period(start, start.plusSeconds(3600)),
                201
        );
    }

    // OH-01
    @Test
    void globalWeekContainsSevenDays() throws Exception {

        var result = request(get(GLOBAL), null, 200);

        assertEquals(7, result.size());

        for (int i = 0; i < 7; i++) {
            assertEquals(
                    i + 1,
                    result.get(i).get("dayOfWeek").asInt()
            );
        }
    }

    // OH-02
    @Test
    void updatesGlobalHours() throws Exception {

        var result = request(
                put(GLOBAL + "/1"),
                open("08:00", "17:30"),
                200
        );

        assertEquals(
                "GLOBAL",
                result.get("source").asString()
        );

        assertFalse(result.get("closed").asBoolean());

        var week = request(get(GLOBAL), null, 200);

        assertEquals(
                "GLOBAL",
                week.get(0).get("source").asString()
        );
    }

    // OH-03
    @Test
    void rejectsInvalidDay() throws Exception {

        request(
                put(GLOBAL + "/8"),
                open("08:00", "17:00"),
                400
        );
    }

    // OH-04
    @Test
    void rejectsInvalidSlot() throws Exception {

        request(
                put(GLOBAL + "/1"),
                open("08:15", "17:00"),
                400
        );
    }

    // OH-05
    @Test
    void rejectsOvernightHours() throws Exception {

        request(
                put(GLOBAL + "/1"),
                open("20:00", "08:00"),
                400
        );
    }

    // OH-06
    @Test
    void rejectsMidnightClosing() throws Exception {

        request(
                put(GLOBAL + "/1"),
                open("08:00", "24:00"),
                400
        );
    }

    // OH-07
    @Test
    void roomOverrideTakesPriority() throws Exception {

        long roomId = room();

        request(
                put(GLOBAL + "/1"),
                open("08:00", "17:00"),
                200
        );

        var result = request(
                put(hours(roomId) + "/1"),
                open("09:00", "18:00"),
                200
        );

        assertEquals(
                "ROOM_OVERRIDE",
                result.get("source").asString()
        );

        request(
                put(GLOBAL + "/1"),
                open("10:00", "16:00"),
                200
        );

        var week = request(
                get(hours(roomId)), null, 200
        );

        assertEquals(
                "ROOM_OVERRIDE",
                week.get(0).get("source").asString()
        );

        assertEquals(
                java.time.LocalTime.of(9, 0),
                java.time.LocalTime.parse(
                        week.get(0).get("openTime").asString()
                )
        );
    }

    // OH-08
    @Test
    void resetReturnsToGlobalHours() throws Exception {

        long roomId = room();

        request(
                put(GLOBAL + "/1"),
                open("08:00", "17:00"),
                200
        );

        request(
                put(hours(roomId) + "/1"),
                open("09:00", "18:00"),
                200
        );

        var result = request(
                delete(hours(roomId) + "/1"),
                null,
                200
        );

        assertEquals(
                "GLOBAL",
                result.get("source").asString()
        );

        assertEquals(
                java.time.LocalTime.of(8, 0),
                java.time.LocalTime.parse(
                        result.get("openTime").asString()
                )
        );
    }

    // OH-09
    @Test
    void explicitClosedOverridesGlobal() throws Exception {

        long roomId = room();

        request(
                put(GLOBAL + "/1"),
                open("08:00", "17:00"),
                200
        );

        var result = request(
                put(hours(roomId) + "/1"),
                closed(),
                200
        );

        assertTrue(result.get("closed").asBoolean());

        assertEquals(
                "ROOM_OVERRIDE",
                result.get("source").asString()
        );

        assertTrue(result.get("openTime").isNull());
        assertTrue(result.get("closeTime").isNull());
    }

    // OH-10
    @Test
    void rejectsClosedDayWithOpeningTimes()
            throws Exception {

        request(
                put(GLOBAL + "/1"),
                Map.of(
                        "closed", true,
                        "openTime", "08:00",
                        "closeTime", "17:00"
                ),
                400
        );
    }

    // MT-01
    @Test
    void createsScheduledMaintenance() throws Exception {

        long roomId = room();

        var result = createMaintenance(roomId);

        assertEquals(
                "SCHEDULED",
                result.get("status").asString()
        );

        assertEquals(
                roomId,
                result.get("roomId").asLong()
        );

        var list = request(
                get(maintenance(roomId)), null, 200
        );

        assertEquals(
                1,
                list.get("totalElements").asLong()
        );
    }

    // MT-02
    @Test
    void rejectsOverlappingMaintenance() throws Exception {

        long roomId = room();
        Instant start = future();

        createMaintenance(roomId);

        request(
                post(maintenance(roomId)),
                period(
                        start.plusSeconds(1800),
                        start.plusSeconds(5400)
                ),
                409
        );
    }

    // MT-03
    @Test
    void allowsAdjacentMaintenance() throws Exception {

        long roomId = room();
        Instant start = future();

        createMaintenance(roomId);

        request(
                post(maintenance(roomId)),
                period(
                        start.plusSeconds(3600),
                        start.plusSeconds(7200)
                ),
                201
        );
    }

    // MT-04
    @Test
    void rejectsPastMaintenance() throws Exception {

        long roomId = room();

        Instant start = future().minusSeconds(86400 * 5);

        request(
                post(maintenance(roomId)),
                period(start, start.plusSeconds(3600)),
                400
        );
    }

    // MT-05
    @Test
    void updatesScheduledMaintenance() throws Exception {

        long roomId = room();
        long id = createMaintenance(roomId)
                .get("id").asLong();

        Instant start = future().plusSeconds(7200);

        var result = request(
                patch(maintenance(roomId) + "/" + id),
                period(start, start.plusSeconds(3600)),
                200
        );

        assertEquals(
                start,
                Instant.parse(
                        result.get("startAt").asString()
                )
        );
    }

    // MT-06
    @Test
    void revokesScheduledMaintenance() throws Exception {

        long roomId = room();
        long id = createMaintenance(roomId)
                .get("id").asLong();

        var result = request(
                post(maintenance(roomId) + "/" + id + "/revoke"),
                Map.of(
                        "reason", "Maintenance no longer required",
                        "confirmed", true
                ),
                200
        );

        assertEquals(
                "REVOKED",
                result.get("status").asString()
        );

        assertFalse(result.get("revokedAt").isNull());

        // ช่วงที่ถูกยกเลิกแล้วสามารถสร้างใหม่ได้
        createMaintenance(roomId);
    }

    // MT-07
    @Test
    void rejectsRevokeWithoutConfirmation() throws Exception {

        long roomId = room();
        long id = createMaintenance(roomId)
                .get("id").asLong();

        request(
                post(maintenance(roomId) + "/" + id + "/revoke"),
                Map.of(
                        "reason", "Maintenance cancellation",
                        "confirmed", false
                ),
                400
        );
    }

    // SEC-01
    @Test
    void employeeCannotReadAdminHours() throws Exception {

        var response = mvc.perform(
                get(GLOBAL)
                        .secure(true)
                        .header(
                                "Authorization",
                                "Bearer " + employeeToken
                        )
        ).andReturn().getResponse();

        assertEquals(403, response.getStatus());
    }

    // SEC-02
    @Test
    void hoursMutationRequiresCsrf() throws Exception {

        var response = mvc.perform(
                put(GLOBAL + "/1")
                        .secure(true)
                        .header(
                                "Authorization",
                                "Bearer " + adminToken
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(
                                open("08:00", "17:00")
                        ))
        ).andReturn().getResponse();

        assertEquals(403, response.getStatus());
    }

    // SEC-03
    @Test
    void employeeCannotCreateMaintenance() throws Exception {

        long roomId = room();
        Instant start = future();

        var response = mvc.perform(
                post(maintenance(roomId))
                        .secure(true)
                        .header(
                                "Authorization",
                                "Bearer " + employeeToken
                        )
                        .cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", csrfHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(
                                period(
                                        start,
                                        start.plusSeconds(3600)
                                )
                        ))
        ).andReturn().getResponse();

        assertEquals(403, response.getStatus());
    }

    @Test
    void rejectsClosingLastOpenDay() throws Exception {

        long roomId = room();

        for (int day = 1; day <= 7; day++) {
            request(
                    put(hours(roomId) + "/" + day),
                    day == 1
                            ? open("08:00", "17:00")
                            : closed(),
                    200
            );
        }

        jdbc.update("""
                UPDATE meeting_rooms
                SET status = 'ACTIVE'
                WHERE id = ?
                """, roomId);

        var result = request(
                put(hours(roomId) + "/1"),
                closed(),
                409
        );

        assertEquals(
                "ACTIVE_ROOM_REQUIRES_OPEN_DAY",
                result.get("errorCode").asString()
        );
    }

    @Test
    void rejectsInvalidMaintenanceSlot() throws Exception {

        long roomId = room();
        Instant start = future().plusSeconds(900);

        request(
                post(maintenance(roomId)),
                period(start, start.plusSeconds(3600)),
                400
        );
    }

    @Test
    void allowsMultiDayMaintenance() throws Exception {

        long roomId = room();
        Instant start = future();

        var result = request(
                post(maintenance(roomId)),
                period(start, start.plusSeconds(172800)),
                201
        );

        assertEquals(
                "SCHEDULED",
                result.get("status").asString()
        );
    }

    @Test
    void rejectsMaintenanceFromAnotherRoom() throws Exception {

        long firstRoom = room();
        long secondRoom = room();

        long id = createMaintenance(firstRoom)
                .get("id").asLong();

        Instant start = future();

        request(
                patch(maintenance(secondRoom) + "/" + id),
                period(start, start.plusSeconds(3600)),
                404
        );
    }

    @Test
    void rejectsRepeatedMaintenanceRevoke() throws Exception {

        long roomId = room();

        long id = createMaintenance(roomId)
                .get("id").asLong();

        var body = Map.of(
                "reason", "Maintenance cancelled",
                "confirmed", true
        );

        String endpoint =
                maintenance(roomId) + "/" + id + "/revoke";

        request(post(endpoint), body, 200);
        request(post(endpoint), body, 409);
    }


    private int bookingDay() {
        return future()
                .atZone(java.time.ZoneId.of("Asia/Bangkok"))
                .getDayOfWeek().getValue();
    }

    private long booking(long roomId, String status) {

        Instant start = future();
        Instant end = start.plusSeconds(3600);

        var date = java.sql.Date.valueOf(
                start.atZone(java.time.ZoneId.of("Asia/Bangkok"))
                        .toLocalDate()
        );

        Long policyId = jdbc.queryForObject("""
                SELECT id FROM booking_quota_policies
                WHERE effective_from <= ?
                ORDER BY effective_from DESC
                LIMIT 1
                """, Long.class, date);

        long bookingId = jdbc.queryForObject("""
                INSERT INTO bookings (
                    user_id, room_id, quota_policy_id,
                    booking_date, start_at, end_at,
                    title, participant_count, status
                )
                VALUES (?, ?, ?, ?, ?, ?,
                        'Schedule Conflict Test', 2, ?)
                RETURNING id
                """,
                Long.class,
                adminId,
                roomId,
                policyId,
                date,
                java.sql.Timestamp.from(start),
                java.sql.Timestamp.from(end),
                status
        );

        var stored = jdbc.queryForMap("""
                SELECT
                    booking_date::TEXT AS booking_date,
                    pg_typeof(start_at)::TEXT AS column_type,
                    start_at::TEXT AS stored_start,
                    end_at::TEXT AS stored_end,
                    (start_at AT TIME ZONE
                        'Asia/Bangkok')::TIME::TEXT AS local_start,
                    (end_at AT TIME ZONE
                        'Asia/Bangkok')::TIME::TEXT AS local_end,
                    current_setting('TimeZone') AS db_timezone
                FROM bookings
                WHERE id = ?
                """, bookingId);


        assertEquals(
                "09:00:00",
                stored.get("local_start"),
                stored.toString()
        );

        assertEquals(
                "10:00:00",
                stored.get("local_end"),
                stored.toString()
        );

        return bookingId;
    }

    private void assertBookingConflict(JsonNode result,
                                       String code) {

        assertEquals(code,
                result.get("errorCode").asString());

        assertEquals(1,
                result.get("activeBookingCount").asLong());
    }

    @Test
    void rejectsGlobalHoursBookingConflict() throws Exception {

        long roomId = room();
        int day = bookingDay();

        request(put(GLOBAL + "/" + day),
                open("08:00", "17:00"), 200);

        booking(roomId, "CONFIRMED");

        var result = request(
                put(GLOBAL + "/" + day),
                open("10:00", "17:00"),
                409
        );

        assertBookingConflict(
                result, "OPERATING_HOURS_BOOKING_CONFLICT");
    }

    @Test
    void globalChangeRespectsRoomOverride() throws Exception {

        long roomId = room();
        int day = bookingDay();

        request(put(GLOBAL + "/" + day),
                open("08:00", "17:00"), 200);

        request(put(hours(roomId) + "/" + day),
                open("08:00", "18:00"), 200);

        booking(roomId, "CONFIRMED");

        request(put(GLOBAL + "/" + day),
                open("10:00", "17:00"), 200);

        var week = request(get(hours(roomId)), null, 200);

        assertEquals("ROOM_OVERRIDE",
                week.get(day - 1).get("source").asString());
    }

    @Test
    void rejectsRoomHoursBookingConflict() throws Exception {

        long roomId = room();
        int day = bookingDay();

        request(put(hours(roomId) + "/" + day),
                open("08:00", "17:00"), 200);

        booking(roomId, "CONFIRMED");

        var result = request(
                put(hours(roomId) + "/" + day),
                closed(),
                409
        );

        assertBookingConflict(
                result, "OPERATING_HOURS_BOOKING_CONFLICT");
    }

    @Test
    void rejectsResetWhenGlobalHoursConflict() throws Exception {

        long roomId = room();
        int day = bookingDay();

        request(put(GLOBAL + "/" + day),
                open("10:00", "17:00"), 200);

        request(put(hours(roomId) + "/" + day),
                open("08:00", "17:00"), 200);

        booking(roomId, "CONFIRMED");

        var result = request(
                delete(hours(roomId) + "/" + day),
                null,
                409
        );

        assertBookingConflict(
                result, "OPERATING_HOURS_BOOKING_CONFLICT");
    }

    @Test
    void rejectsMaintenanceBookingConflict() throws Exception {

        long roomId = room();

        booking(roomId, "CONFIRMED");

        var result = request(
                post(maintenance(roomId)),
                period(future(), future().plusSeconds(3600)),
                409
        );

        assertBookingConflict(
                result, "MAINTENANCE_BOOKING_CONFLICT");
    }

    @Test
    void allowsMaintenanceAdjacentToBooking() throws Exception {

        long roomId = room();

        booking(roomId, "CONFIRMED");

        Instant start = future().plusSeconds(3600);

        request(
                post(maintenance(roomId)),
                period(start, start.plusSeconds(3600)),
                201
        );
    }

    @Test
    void rejectsMaintenanceUpdateIntoBooking() throws Exception {

        long roomId = room();

        booking(roomId, "CONFIRMED");

        Instant start = future().plusSeconds(7200);

        long id = request(
                post(maintenance(roomId)),
                period(start, start.plusSeconds(3600)),
                201
        ).get("id").asLong();

        var result = request(
                patch(maintenance(roomId) + "/" + id),
                period(future(), future().plusSeconds(3600)),
                409
        );

        assertBookingConflict(
                result, "MAINTENANCE_BOOKING_CONFLICT");
    }


    @Test
    void persistsLocalTimeWithoutTimezoneShift()
            throws Exception {

        long roomId = room();

        request(
                put(GLOBAL + "/1"),
                open("08:00", "17:30"),
                200
        );

        request(
                put(hours(roomId) + "/1"),
                open("09:00", "18:30"),
                200
        );

        var global = jdbc.queryForMap("""
                SELECT open_time::TEXT AS opening,
                       close_time::TEXT AS closing
                FROM default_operating_hours
                WHERE day_of_week = 1
                """);

        assertEquals("08:00:00", global.get("opening"));
        assertEquals("17:30:00", global.get("closing"));

        var override = jdbc.queryForMap("""
                SELECT open_time::TEXT AS opening,
                       close_time::TEXT AS closing
                FROM room_operating_hours
                WHERE room_id = ?
                  AND day_of_week = 1
                """, roomId);

        assertEquals("09:00:00", override.get("opening"));
        assertEquals("18:30:00", override.get("closing"));
    }

}
