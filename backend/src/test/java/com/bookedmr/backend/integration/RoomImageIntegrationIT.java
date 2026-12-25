package com.bookedmr.backend.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.WebApplicationContext;

import com.bookedmr.backend.auth.entity.AuthSession;
import com.bookedmr.backend.auth.repository.AuthSessionRepository;
import com.bookedmr.backend.auth.security.AccessTokens;
import com.bookedmr.backend.room.service.RoomScheduleLock;

@GuardedApplicationTest
class RoomImageIntegrationIT {

    @Autowired JdbcTemplate jdbc;

    @Autowired
    com.bookedmr.backend.room.service.RoomImageService imageService;

    @org.junit.jupiter.api.io.TempDir
    static java.nio.file.Path imageDirectory;
    @Autowired PlatformTransactionManager manager;
    @Autowired RoomScheduleLock scheduleLock;

    @Autowired WebApplicationContext context;
    @Autowired AuthSessionRepository sessions;
    @Autowired AccessTokens tokens;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add(
                "bookedmr.room.image.directory",
                () -> imageDirectory.toAbsolutePath().toString()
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

    // ทุก Transaction ที่ใช้ทดสอบมี Timeout
    private TransactionTemplate transaction() {
        var tx = new TransactionTemplate(manager);
        tx.setTimeout(10);
        return tx;
    }

    private void configureTimeouts() {
        jdbc.execute("SET LOCAL lock_timeout = '500ms'");
        jdbc.execute("SET LOCAL statement_timeout = '5s'");
    }

    private void assertSqlState(
            Throwable failure, String expected
    ) {
        Throwable cause = failure;

        while (cause != null) {
            if (cause instanceof SQLException sql
                    && expected.equals(sql.getSQLState())) {
                return;
            }

            cause = cause.getCause();
        }

        fail("Expected PostgreSQL SQLSTATE " + expected, failure);
    }


    private String tag() {
        return UUID.randomUUID().toString()
                .substring(0, 12)
                .toUpperCase(Locale.ROOT);
    }

    private Long adminId() {
        return jdbc.queryForObject("""
                SELECT id FROM users
                WHERE role = 'ADMIN'
                  AND status = 'ACTIVE'
                ORDER BY id LIMIT 1
                """, Long.class);
    }


    private byte[] png(java.awt.Color color) throws Exception {

        var image = new java.awt.image.BufferedImage(
                800, 600,
                java.awt.image.BufferedImage.TYPE_INT_RGB
        );

        var graphics = image.createGraphics();

        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, 800, 600);
        } finally {
            graphics.dispose();
        }

        var output = new java.io.ByteArrayOutputStream();

        assertTrue(javax.imageio.ImageIO.write(
                image, "png", output));

        return output.toByteArray();
    }

    private long[] createRoomFixture() {

        String tag = tag();

        return transaction().execute(status -> {

            Long building = jdbc.queryForObject("""
                    INSERT INTO buildings (code, name, status)
                    VALUES (?, 'Image Test Building', 'ACTIVE')
                    RETURNING id
                    """, Long.class, "IB-" + tag);

            Long floor = jdbc.queryForObject("""
                    INSERT INTO floors (
                        building_id, code, name, status
                    )
                    VALUES (?, 'F1', 'Image Floor', 'ACTIVE')
                    RETURNING id
                    """, Long.class, building);

            Long room = jdbc.queryForObject("""
                    INSERT INTO meeting_rooms (
                        floor_id, code, name, capacity, status
                    )
                    VALUES (?, ?, 'Image Room', 10, 'ACTIVE')
                    RETURNING id
                    """, Long.class, floor, "IR-" + tag);

            return new long[]{building, floor, room};
        });
    }

    private String reference(long room) {

        return jdbc.queryForObject("""
                SELECT image_path FROM meeting_rooms
                WHERE id = ?
                """, String.class, room);
    }

    private java.nio.file.Path imagePath(String ref) {

        assertNotNull(ref);

        assertEquals(ref,
                UUID.fromString(ref).toString());

        return imageDirectory.resolve(ref + ".jpg");
    }

    private void cleanup(long[] ids, UUID sessionId) {

        transaction().executeWithoutResult(status -> {

            jdbc.update("""
                    DELETE FROM audit_logs
                    WHERE module = 'M04'
                      AND entity_type = 'MEETING_ROOM'
                      AND entity_id = ?
                    """, Long.toString(ids[2]));

            jdbc.update(
                    "DELETE FROM meeting_rooms WHERE id = ?",
                    ids[2]);

            jdbc.update(
                    "DELETE FROM floors WHERE id = ?",
                    ids[1]);

            jdbc.update(
                    "DELETE FROM buildings WHERE id = ?",
                    ids[0]);

            if (sessionId != null) {
                jdbc.update(
                        "DELETE FROM auth_sessions WHERE id = ?",
                        sessionId);
            }
        });
    }

    @Test
    void uploadReplaceAndDeleteImage() throws Exception {

        long[] ids = createRoomFixture();
        long actor = adminId();

        UUID sessionId = null;

        try {
            var session = sessions.save(
                    new AuthSession(actor, Instant.now()));

            sessionId = session.getId();

            assertFalse(TransactionSynchronizationManager
                    .isActualTransactionActive());

            imageService.upload(
                    actor, sessionId, ids[2],
                    new java.io.ByteArrayInputStream(
                            png(java.awt.Color.BLUE)),
                    "image/png"
            );

            String first = reference(ids[2]);

            assertTrue(java.nio.file.Files.exists(
                    imagePath(first)));

            byte[] result = imageService.adminRead(
                    actor, sessionId, ids[2]);

            assertNotNull(result);
            assertEquals(255, result[0] & 255);
            assertEquals(216, result[1] & 255);

            imageService.upload(
                    actor, sessionId, ids[2],
                    new java.io.ByteArrayInputStream(
                            png(java.awt.Color.RED)),
                    "image/png"
            );

            String second = reference(ids[2]);

            assertNotEquals(first, second);

            assertFalse(java.nio.file.Files.exists(
                    imagePath(first)));

            assertTrue(java.nio.file.Files.exists(
                    imagePath(second)));

            imageService.remove(
                    actor, sessionId, ids[2]);

            assertNull(reference(ids[2]));

            assertFalse(java.nio.file.Files.exists(
                    imagePath(second)));

            assertNull(imageService.adminRead(
                    actor, sessionId, ids[2]));

            assertEquals(3L, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM audit_logs
                    WHERE module = 'M04'
                      AND entity_type = 'MEETING_ROOM'
                      AND entity_id = ?
                      AND event_type IN (
                          'ROOM_IMAGE_UPLOADED',
                          'ROOM_IMAGE_REPLACED',
                          'ROOM_IMAGE_REMOVED'
                      )
                      AND outcome = 'SUCCESS'
                    """, Long.class,
                    Long.toString(ids[2])).longValue());

        } finally {
            cleanup(ids, sessionId);
        }
    }

    @Test
    void rollbackPreservesOriginalImage() throws Exception {

        long[] ids = createRoomFixture();
        long actor = adminId();

        UUID sessionId = null;

        try {
            var session = sessions.save(
                    new AuthSession(actor, Instant.now()));

            sessionId = session.getId();

            UUID sid = sessionId;

            imageService.upload(
                    actor, sid, ids[2],
                    new java.io.ByteArrayInputStream(
                            png(java.awt.Color.BLUE)),
                    "image/png"
            );

            String original = reference(ids[2]);

            String[] replacement = new String[1];

            byte[] newImage = png(java.awt.Color.RED);

            assertThrows(IllegalStateException.class, () ->
                    transaction().executeWithoutResult(status -> {

                        imageService.upload(
                                actor, sid, ids[2],
                                new java.io.ByteArrayInputStream(
                                        newImage),
                                "image/png"
                        );

                        replacement[0] = reference(ids[2]);

                        assertNotEquals(
                                original, replacement[0]);

                        assertTrue(java.nio.file.Files.exists(
                                imagePath(replacement[0])));

                        throw new IllegalStateException(
                                "Intentional rollback");
                    })
            );

            assertNotNull(replacement[0]);

            assertEquals(original, reference(ids[2]));

            assertTrue(java.nio.file.Files.exists(
                    imagePath(original)));

            assertFalse(java.nio.file.Files.exists(
                    imagePath(replacement[0])));

            assertEquals(0L, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM audit_logs
                    WHERE module = 'M04'
                      AND entity_type = 'MEETING_ROOM'
                      AND entity_id = ?
                      AND event_type = 'ROOM_IMAGE_REPLACED'
                    """, Long.class,
                    Long.toString(ids[2])).longValue());

        } finally {
            cleanup(ids, sessionId);
        }
    }

    @Test
    void invalidUploadPreservesOriginalImage() throws Exception {

        long[] ids = createRoomFixture();
        long actor = adminId();

        UUID sessionId = null;

        try {
            var session = sessions.save(
                    new AuthSession(actor, Instant.now()));

            sessionId = session.getId();

            UUID sid = sessionId;

            imageService.upload(
                    actor, sid, ids[2],
                    new java.io.ByteArrayInputStream(
                            png(java.awt.Color.BLUE)),
                    "image/png"
            );

            String original = reference(ids[2]);

            assertThrows(
                    com.bookedmr.backend.room.service.RoomFailure.class,
                    () -> imageService.upload(
                            actor, sid, ids[2],
                            new java.io.ByteArrayInputStream(
                                    new byte[]{1, 2, 3}),
                            "image/png")
            );

            assertEquals(original, reference(ids[2]));

            assertTrue(java.nio.file.Files.exists(
                    imagePath(original)));

        } finally {
            cleanup(ids, sessionId);
        }
    }

    @Test
    void rejectsUnauthenticatedAccess() throws Exception {

        var mvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        assertEquals(401, mvc.perform(
                get("/api/admin/rooms/1/image")
                        .secure(true)
        ).andReturn().getResponse().getStatus());

        assertEquals(401, mvc.perform(
                get("/api/rooms/1/image")
                        .secure(true)
        ).andReturn().getResponse().getStatus());
    }
}
