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
class RoomImageSecurityIT {

    private static final String BASE = "/api/admin/rooms";

    @org.junit.jupiter.api.io.TempDir
    static java.nio.file.Path imageDirectory;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add(
                "bookedmr.room.image.directory",
                () -> imageDirectory.resolve("room-images")
                        .toAbsolutePath().toString()
        );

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


    private long imageRoom() {

        return jdbc.queryForObject("""
                INSERT INTO meeting_rooms (
                    floor_id, code, name, capacity, status
                )
                VALUES (?, ?, 'Image Test Room', 10, 'ACTIVE')
                RETURNING id
                """,
                Long.class,
                floorId,
                "IMG-" + suffix
        );
    }

    private byte[] png() throws Exception {

        var image = new java.awt.image.BufferedImage(
                800, 600,
                java.awt.image.BufferedImage.TYPE_INT_RGB
        );

        var output = new java.io.ByteArrayOutputStream();

        assertTrue(javax.imageio.ImageIO.write(
                image, "png", output));

        return output.toByteArray();
    }

    private String adminUrl(long roomId) {
        return BASE + "/" + roomId + "/image";
    }

    private String employeeUrl(long roomId) {
        return "/api/rooms/" + roomId + "/image";
    }

    private org.springframework.mock.web.MockHttpServletResponse
            execute(
                    MockHttpServletRequestBuilder builder,
                    String token,
                    boolean csrf,
                    int expected
            ) throws Exception {

        builder.secure(true);

        if (token != null) {
            builder.header(
                    "Authorization",
                    "Bearer " + token
            );
        }

        if (csrf) {
            builder.cookie(csrfCookie)
                    .header("X-XSRF-TOKEN", csrfHeader);
        }

        var response = mvc.perform(builder)
                .andReturn().getResponse();

        assertEquals(
                expected,
                response.getStatus(),
                response.getContentAsString()
        );

        em.flush();
        em.clear();

        return response;
    }

    private void upload(long roomId) throws Exception {

        var response = execute(
                put(adminUrl(roomId))
                        .contentType("image/png")
                        .content(png()),
                adminToken,
                true,
                200
        );

        assertTrue(json.readTree(
                response.getContentAsByteArray()
        ).get("hasImage").asBoolean());
    }

    private void assertJpeg(
            org.springframework.mock.web.MockHttpServletResponse
                    response
    ) throws Exception {

        assertEquals(
                "image/jpeg",
                response.getContentType()
        );

        assertTrue(response.getHeader("Cache-Control")
                .contains("no-store"));

        assertEquals(
                "nosniff",
                response.getHeader("X-Content-Type-Options")
        );

        byte[] bytes = response.getContentAsByteArray();

        assertEquals(255, bytes[0] & 255);
        assertEquals(216, bytes[1] & 255);

        assertNotNull(javax.imageio.ImageIO.read(
                new java.io.ByteArrayInputStream(bytes)));
    }

    // IMG-HTTP-01
    @Test
    void adminImageLifecycle() throws Exception {

        long room = imageRoom();

        execute(
                get(adminUrl(room)),
                adminToken, false, 204
        );

        upload(room);

        assertJpeg(execute(
                get(adminUrl(room)),
                adminToken, false, 200
        ));

        upload(room);

        assertJpeg(execute(
                get(adminUrl(room)),
                adminToken, false, 200
        ));

        var removed = execute(
                delete(adminUrl(room)),
                adminToken, true, 200
        );

        assertFalse(json.readTree(
                removed.getContentAsByteArray()
        ).get("hasImage").asBoolean());

        execute(
                get(adminUrl(room)),
                adminToken, false, 204
        );
    }

    // IMG-HTTP-02
    @Test
    void employeeCanReadButCannotModify()
            throws Exception {

        long room = imageRoom();

        upload(room);

        assertJpeg(execute(
                get(employeeUrl(room)),
                employeeToken, false, 200
        ));

        execute(
                get(adminUrl(room)),
                employeeToken, false, 403
        );

        execute(
                put(adminUrl(room))
                        .contentType("image/png")
                        .content(png()),
                employeeToken, true, 403
        );

        execute(
                delete(adminUrl(room)),
                employeeToken, true, 403
        );

        assertJpeg(execute(
                get(employeeUrl(room)),
                employeeToken, false, 200
        ));
    }

    // IMG-HTTP-03
    @Test
    void mutationsRequireCsrf() throws Exception {

        long room = imageRoom();

        execute(
                put(adminUrl(room))
                        .contentType("image/png")
                        .content(png()),
                adminToken, false, 403
        );

        upload(room);

        execute(
                delete(adminUrl(room)),
                adminToken, false, 403
        );

        assertJpeg(execute(
                get(adminUrl(room)),
                adminToken, false, 200
        ));
    }

    // IMG-HTTP-04
    @Test
    void inactiveLocationsHideImageFromEmployee()
            throws Exception {

        long room = imageRoom();

        upload(room);

        jdbc.update("""
                UPDATE meeting_rooms
                SET status = 'INACTIVE'
                WHERE id = ?
                """, room);

        em.clear();

        execute(
                get(employeeUrl(room)),
                employeeToken, false, 404
        );

        assertJpeg(execute(
                get(adminUrl(room)),
                adminToken, false, 200
        ));

        jdbc.update("""
                UPDATE meeting_rooms
                SET status = 'ACTIVE'
                WHERE id = ?
                """, room);

        jdbc.update("""
                UPDATE floors
                SET status = 'INACTIVE'
                WHERE id = ?
                """, floorId);

        em.clear();

        execute(
                get(employeeUrl(room)),
                employeeToken, false, 404
        );

        jdbc.update("""
                UPDATE floors
                SET status = 'ACTIVE'
                WHERE id = ?
                """, floorId);

        jdbc.update("""
                UPDATE buildings
                SET status = 'INACTIVE'
                WHERE id = ?
                """, buildingId);

        em.clear();

        execute(
                get(employeeUrl(room)),
                employeeToken, false, 404
        );

        assertJpeg(execute(
                get(adminUrl(room)),
                adminToken, false, 200
        ));

        jdbc.update("""
                UPDATE buildings
                SET status = 'ACTIVE'
                WHERE id = ?
                """, buildingId);

        em.clear();

        assertJpeg(execute(
                get(employeeUrl(room)),
                employeeToken, false, 200
        ));
    }

    // IMG-HTTP-05
    @Test
    void missingRoomReturnsNotFound() throws Exception {

        execute(
                get(adminUrl(Long.MAX_VALUE)),
                adminToken, false, 404
        );

        execute(
                get(employeeUrl(Long.MAX_VALUE)),
                employeeToken, false, 404
        );
    }

    // IMG-HTTP-06
    @Test
    void employeeWithoutRoomImageGetsNoContent()
            throws Exception {

        long room = imageRoom();

        execute(
                get(employeeUrl(room)),
                employeeToken, false, 204
        );
    }
}
