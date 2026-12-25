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
class EquipmentManagementIT {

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

        return response.getContentAsByteArray().length == 0
                ? null
                : json.readTree(response.getContentAsByteArray());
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


    private static final String EQ = "/api/admin/equipment";

    private JsonNode createEquipment() throws Exception {
        return request(post(EQ), Map.of(
                "code", "eq-" + suffix,
                "name", "Equipment " + suffix,
                "description", "Integration test"
        ), 201);
    }

    private String assignmentPath(long roomId, long equipmentId) {
        return BASE + "/" + roomId
                + "/equipment/" + equipmentId;
    }

    private JsonNode equipmentStatus(
            long id, String status, int expected
    ) throws Exception {
        return request(
                patch(EQ + "/" + id + "/status"),
                Map.of(
                        "status", status,
                        "reason", "Integration test reason",
                        "confirmed", true
                ), expected
        );
    }

    @Test
    void enforcesAuthorizationAndCsrf() throws Exception {
        assertEquals(401, mvc.perform(
                get(EQ).secure(true)
        ).andReturn().getResponse().getStatus());

        assertEquals(403, mvc.perform(
                get(EQ).secure(true)
                        .header("Authorization",
                                "Bearer " + employeeToken)
        ).andReturn().getResponse().getStatus());

        assertEquals(403, mvc.perform(
                post(EQ).secure(true)
                        .header("Authorization",
                                "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
        ).andReturn().getResponse().getStatus());
    }

    @Test
    void createsActiveEquipmentAndNormalizesCode() throws Exception {
        var item = createEquipment();

        assertEquals("EQ-" + suffix,
                item.get("code").asString());

        assertEquals("ACTIVE",
                item.get("status").asString());

        assertEquals(0,
                item.get("assignedRoomCount").asLong());
    }

    @Test
    void searchesAndPaginatesEquipment() throws Exception {
        createEquipment();

        var result = request(
                get(EQ)
                        .param("q", suffix)
                        .param("status", "ACTIVE")
                        .param("page", "0")
                        .param("size", "10"),
                null, 200
        );

        assertEquals(1,
                result.get("totalElements").asLong());
    }

    @Test
    void rejectsDuplicateCodeIgnoringCase() throws Exception {
        createEquipment();

        var result = request(post(EQ), Map.of(
                "code", "eq-" + suffix,
                "name", "Different " + suffix
        ), 409);

        assertEquals("EQUIPMENT_CODE_CONFLICT",
                result.get("errorCode").asString());
    }

    @Test
    void rejectsDuplicateNameIgnoringCase() throws Exception {
        createEquipment();

        var result = request(post(EQ), Map.of(
                "code", "OTHER-" + suffix,
                "name", "equipment " + suffix
        ), 409);

        assertEquals("EQUIPMENT_NAME_CONFLICT",
                result.get("errorCode").asString());
    }

    @Test
    void updatesEquipment() throws Exception {
        long id = createEquipment().get("id").asLong();

        var result = request(patch(EQ + "/" + id), Map.of(
                "code", "NEW-" + suffix,
                "name", "Updated " + suffix,
                "description", "Updated description"
        ), 200);

        assertEquals("NEW-" + suffix,
                result.get("code").asString());

        assertEquals("Updated " + suffix,
                result.get("name").asString());
    }

    @Test
    void rejectsInvalidEquipmentCode() throws Exception {
        var result = request(post(EQ), Map.of(
                "code", "INVALID CODE!",
                "name", "Invalid equipment"
        ), 400);

        assertEquals("INVALID_INPUT",
                result.get("errorCode").asString());
    }

    @Test
    void requiresStatusConfirmation() throws Exception {
        long id = createEquipment().get("id").asLong();

        request(patch(EQ + "/" + id + "/status"), Map.of(
                "status", "INACTIVE",
                "reason", "Integration test reason",
                "confirmed", false
        ), 400);
    }

    @Test
    void assignsEquipmentAndUpdatesQuantity() throws Exception {
        long room = createRoom().get("id").asLong();
        long item = createEquipment().get("id").asLong();

        String path = assignmentPath(room, item);

        var created = request(
                put(path), Map.of("quantity", 2), 200
        );

        assertEquals(2, created.get("quantity").asInt());

        var updated = request(
                put(path), Map.of("quantity", 5), 200
        );

        assertEquals(5, updated.get("quantity").asInt());

        assertEquals(1L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM room_equipment
                WHERE room_id = ? AND equipment_id = ?
                """, Long.class, room, item));

        var result = request(
                get(BASE + "/" + room + "/equipment"),
                null, 200
        );

        assertEquals(1, result.size());
        assertEquals(5, result.get(0).get("quantity").asInt());
    }

    @Test
    void rejectsInvalidQuantity() throws Exception {
        long room = createRoom().get("id").asLong();
        long item = createEquipment().get("id").asLong();

        for (int quantity : new int[]{0, -1}) {
            request(
                    put(assignmentPath(room, item)),
                    Map.of("quantity", quantity),
                    400
            );
        }

        assertEquals(0L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM room_equipment
                WHERE room_id = ? AND equipment_id = ?
                """, Long.class, room, item));
    }

    @Test
    void rejectsInactiveEquipmentAssignment() throws Exception {
        long room = createRoom().get("id").asLong();
        long item = createEquipment().get("id").asLong();

        equipmentStatus(item, "INACTIVE", 200);

        var result = request(
                put(assignmentPath(room, item)),
                Map.of("quantity", 1),
                409
        );

        assertEquals("EQUIPMENT_INACTIVE",
                result.get("errorCode").asString());
    }

    @Test
    void preservesAssignmentDuringEquipmentLifecycle()
            throws Exception {

        long room = createRoom().get("id").asLong();
        long item = createEquipment().get("id").asLong();

        String path = assignmentPath(room, item);

        request(put(path), Map.of("quantity", 3), 200);

        equipmentStatus(item, "INACTIVE", 200);

        var inactive = request(
                get(BASE + "/" + room + "/equipment"),
                null, 200
        );

        assertEquals(1, inactive.size());
        assertEquals("INACTIVE",
                inactive.get(0).get("status").asString());

        request(put(path), Map.of("quantity", 4), 409);

        equipmentStatus(item, "ACTIVE", 200);

        var active = request(
                get(BASE + "/" + room + "/equipment"),
                null, 200
        );

        assertEquals("ACTIVE",
                active.get(0).get("status").asString());

        assertEquals(3,
                active.get(0).get("quantity").asInt());
    }

    @Test
    void removesAssignmentWithoutDeletingEquipment()
            throws Exception {

        long room = createRoom().get("id").asLong();
        long item = createEquipment().get("id").asLong();

        String path = assignmentPath(room, item);

        request(put(path), Map.of("quantity", 1), 200);
        equipmentStatus(item, "INACTIVE", 200);
        request(delete(path), null, 204);

        assertEquals(0L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM room_equipment
                WHERE room_id = ? AND equipment_id = ?
                """, Long.class, room, item));

        assertEquals(1L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM equipment WHERE id = ?
                """, Long.class, item));
    }

    @Test
    void filtersRoomsByEquipment() throws Exception {
        long room = createRoom().get("id").asLong();
        long item = createEquipment().get("id").asLong();

        request(post(BASE),
                roomBody("OTHER-" + suffix, 10), 201);

        request(
                put(assignmentPath(room, item)),
                Map.of("quantity", 2), 200
        );

        var result = request(
                get(BASE)
                        .param("buildingId", buildingId.toString())
                        .param("equipmentId", Long.toString(item)),
                null, 200
        );

        assertEquals(1,
                result.get("totalElements").asLong());

        assertEquals(room,
                result.get("content").get(0).get("id").asLong());
    }

    @Test
    void recordsSuccessfulEquipmentAudit() throws Exception {
        long item = createEquipment().get("id").asLong();

        assertEquals(1L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_logs
                WHERE module = 'M04'
                  AND event_type = 'EQUIPMENT_CREATED'
                  AND entity_type = 'EQUIPMENT'
                  AND entity_id = ?
                  AND outcome = 'SUCCESS'
                """, Long.class, Long.toString(item)));
    }
}
