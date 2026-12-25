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
class EquipmentConcurrencyIT {

    @Autowired JdbcTemplate jdbc;

    @Autowired
    com.bookedmr.backend.room.service.EquipmentService equipmentService;
    @Autowired PlatformTransactionManager manager;
    @Autowired RoomScheduleLock scheduleLock;

    @Autowired WebApplicationContext context;
    @Autowired AuthSessionRepository sessions;
    @Autowired AccessTokens tokens;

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

    // EQ-CON-01
    @Test
    void concurrentAssignmentsCannotCreateDuplicateRows()
            throws Exception {

        String tag = tag();
        var tx = transaction();

        long[] ids = tx.execute(status -> {

            Long building = jdbc.queryForObject("""
                    INSERT INTO buildings (code, name, status)
                    VALUES (?, ?, 'ACTIVE')
                    RETURNING id
                    """, Long.class,
                    "EB-" + tag, "Equipment Test Building");

            Long floor = jdbc.queryForObject("""
                    INSERT INTO floors (
                        building_id, code, name, status
                    )
                    VALUES (?, 'F1', 'Test Floor', 'ACTIVE')
                    RETURNING id
                    """, Long.class, building);

            Long room = jdbc.queryForObject("""
                    INSERT INTO meeting_rooms (
                        floor_id, code, name, capacity, status
                    )
                    VALUES (?, ?, 'Test Room', 10, 'INACTIVE')
                    RETURNING id
                    """, Long.class, floor, "ER-" + tag);

            Long item = jdbc.queryForObject("""
                    INSERT INTO equipment (code, name, status)
                    VALUES (?, ?, 'ACTIVE')
                    RETURNING id
                    """, Long.class,
                    "EQ-" + tag, "Equipment " + tag);

            return new long[]{
                    building, floor, room, item
            };
        });

        try {
            try (var pool = Executors.newSingleThreadExecutor()) {

                tx.executeWithoutResult(owner -> {
                    configureTimeouts();

                    jdbc.update("""
                            INSERT INTO room_equipment (
                                room_id, equipment_id, quantity
                            )
                            VALUES (?, ?, 2)
                            """, ids[2], ids[3]);

                    var contender = pool.submit(() ->
                            tx.executeWithoutResult(other -> {
                                other.setRollbackOnly();
                                configureTimeouts();

                                jdbc.update("""
                                        INSERT INTO room_equipment (
                                            room_id,
                                            equipment_id,
                                            quantity
                                        )
                                        VALUES (?, ?, 5)
                                        """, ids[2], ids[3]);
                            })
                    );

                    var failure = assertThrows(
                            ExecutionException.class,
                            () -> contender.get(
                                    8, TimeUnit.SECONDS)
                    );

                    assertSqlState(failure, "55P03");
                });
            }

            tx.executeWithoutResult(status -> {
                status.setRollbackOnly();

                var failure = assertThrows(
                        org.springframework.dao
                                .DataIntegrityViolationException.class,
                        () -> jdbc.update("""
                                INSERT INTO room_equipment (
                                    room_id,
                                    equipment_id,
                                    quantity
                                )
                                VALUES (?, ?, 5)
                                """, ids[2], ids[3])
                );

                assertSqlState(failure, "23505");
            });

            assertEquals(1L, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM room_equipment
                    WHERE room_id = ? AND equipment_id = ?
                    """, Long.class, ids[2], ids[3]).longValue());

            assertEquals(2, jdbc.queryForObject("""
                    SELECT quantity FROM room_equipment
                    WHERE room_id = ? AND equipment_id = ?
                    """, Integer.class, ids[2], ids[3]).intValue());

        } finally {
            tx.executeWithoutResult(status -> {
                jdbc.update("""
                        DELETE FROM room_equipment
                        WHERE room_id = ? AND equipment_id = ?
                        """, ids[2], ids[3]);

                jdbc.update(
                        "DELETE FROM meeting_rooms WHERE id = ?",
                        ids[2]);

                jdbc.update(
                        "DELETE FROM equipment WHERE id = ?",
                        ids[3]);

                jdbc.update(
                        "DELETE FROM floors WHERE id = ?",
                        ids[1]);

                jdbc.update(
                        "DELETE FROM buildings WHERE id = ?",
                        ids[0]);
            });
        }

        assertEquals(0L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM equipment WHERE id = ?
                """, Long.class, ids[3]).longValue());
    }

    // EQ-TX-01
    @Test
    void equipmentApiWorksWithoutOuterTransaction()
            throws Exception {

        assertFalse(TransactionSynchronizationManager
                .isActualTransactionActive());

        String tag = tag();
        String code = "ET-" + tag;

        var session = sessions.save(
                new AuthSession(adminId(), Instant.now())
        );

        try {
            String bearer =
                    tokens.issue(session).getTokenValue();

            var mvc = MockMvcBuilders
                    .webAppContextSetup(context)
                    .apply(springSecurity())
                    .build();

            var csrf = mvc.perform(
                    get("/api/auth/csrf").secure(true)
            ).andReturn().getResponse();

            assertEquals(200, csrf.getStatus());

            var cookie = csrf.getCookie("__Host-XSRF-TOKEN");

            assertNotNull(cookie);

            var matcher = java.util.regex.Pattern
                    .compile("\"token\"\\s*:\\s*\"([^\"]+)\"")
                    .matcher(csrf.getContentAsString());

            assertTrue(matcher.find());

            String csrfToken = matcher.group(1);

            var created = mvc.perform(
                    post("/api/admin/equipment")
                            .secure(true)
                            .header("Authorization",
                                    "Bearer " + bearer)
                            .cookie(cookie)
                            .header("X-XSRF-TOKEN", csrfToken)
                            .contentType("application/json")
                            .content("""
                                    {
                                      "code": "%s",
                                      "name": "Equipment %s"
                                    }
                                    """.formatted(code, tag))
            ).andReturn().getResponse();

            assertEquals(201, created.getStatus(),
                    created.getContentAsString());

            assertEquals(1L, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM equipment
                    WHERE code = ?
                    """, Long.class, code).longValue());

            var listed = mvc.perform(
                    get("/api/admin/equipment")
                            .secure(true)
                            .header("Authorization",
                                    "Bearer " + bearer)
                            .param("q", code)
            ).andReturn().getResponse();

            assertEquals(200, listed.getStatus(),
                    listed.getContentAsString());

            assertTrue(
                    listed.getContentAsString().contains(code)
            );

            assertFalse(TransactionSynchronizationManager
                    .isActualTransactionActive());

        } finally {
            transaction().executeWithoutResult(status -> {

                jdbc.update("""
                        DELETE FROM audit_logs
                        WHERE module = 'M04'
                          AND entity_type = 'EQUIPMENT'
                          AND entity_id IN (
                              SELECT id::text
                              FROM equipment
                              WHERE code = ?
                          )
                        """, code);

                jdbc.update("""
                        DELETE FROM equipment WHERE code = ?
                        """, code);

                jdbc.update("""
                        DELETE FROM auth_sessions WHERE id = ?
                        """, session.getId());
            });
        }
    }

    // EQ-TX-02
    @Test
    void equipmentAndAuditRollbackTogether() {

        String tag = tag();
        String code = "RB-" + tag;

        Long actor = adminId();

        var session = sessions.save(
                new AuthSession(actor, Instant.now())
        );

        try {
            long[] createdId = new long[1];

            assertThrows(IllegalStateException.class, () ->
                    transaction().executeWithoutResult(status -> {

                        var result = equipmentService.create(
                                actor,
                                session.getId(),
                                new com.bookedmr.backend.room.dto
                                        .EquipmentDtos
                                        .CreateEquipmentRequest(
                                                code,
                                                "Rollback " + tag,
                                                "Rollback test"
                                        )
                        );

                        createdId[0] = result.id();

                        assertEquals(1L, jdbc.queryForObject("""
                                SELECT COUNT(*) FROM equipment
                                WHERE id = ?
                                """, Long.class,
                                createdId[0]).longValue());

                        assertEquals(1L, jdbc.queryForObject("""
                                SELECT COUNT(*) FROM audit_logs
                                WHERE module = 'M04'
                                  AND event_type = 'EQUIPMENT_CREATED'
                                  AND entity_type = 'EQUIPMENT'
                                  AND entity_id = ?
                                  AND outcome = 'SUCCESS'
                                """, Long.class,
                                Long.toString(
                                        createdId[0])).longValue());

                        throw new IllegalStateException(
                                "Intentional rollback"
                        );
                    })
            );

            assertTrue(createdId[0] > 0);

            assertEquals(0L, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM equipment
                    WHERE code = ?
                    """, Long.class, code).longValue());

            assertEquals(0L, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM audit_logs
                    WHERE module = 'M04'
                      AND entity_type = 'EQUIPMENT'
                      AND entity_id = ?
                    """, Long.class,
                    Long.toString(createdId[0])).longValue());

        } finally {
            jdbc.update("""
                    DELETE FROM auth_sessions WHERE id = ?
                    """, session.getId());
        }
    }
}
