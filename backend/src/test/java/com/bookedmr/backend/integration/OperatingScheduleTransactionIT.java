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
class OperatingScheduleTransactionIT {

    @Autowired JdbcTemplate jdbc;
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


    @Test
    void rejectedHoursUpdateRollsBackDataAndAudit()
            throws Exception {

        assertFalse(TransactionSynchronizationManager
                .isActualTransactionActive());

        String tag = UUID.randomUUID().toString()
                .substring(0, 8).toUpperCase(Locale.ROOT);

        Long adminId = jdbc.queryForObject("""
                SELECT id FROM users
                WHERE role = 'ADMIN' AND status = 'ACTIVE'
                ORDER BY id LIMIT 1
                """, Long.class);

        long[] ids = new long[3];

        var session = sessions.save(
                new AuthSession(adminId, Instant.now()));

        try {
            transaction().executeWithoutResult(status -> {

                ids[0] = jdbc.queryForObject("""
                        INSERT INTO buildings (code, name, status)
                        VALUES (?, 'Schedule TX Building', 'ACTIVE')
                        RETURNING id
                        """, Long.class, "TXB-" + tag);

                ids[1] = jdbc.queryForObject("""
                        INSERT INTO floors (
                            building_id, code, name, status
                        )
                        VALUES (?, 'F1', 'Test Floor', 'ACTIVE')
                        RETURNING id
                        """, Long.class, ids[0]);

                ids[2] = jdbc.queryForObject("""
                        INSERT INTO meeting_rooms (
                            floor_id, code, name, capacity, status
                        )
                        VALUES (?, ?, 'Schedule TX Room', 10, 'ACTIVE')
                        RETURNING id
                        """, Long.class, ids[1], "TXR-" + tag);

                for (int day = 1; day <= 7; day++) {

                    jdbc.update("""
                            INSERT INTO room_operating_hours (
                                room_id, day_of_week,
                                open_time, close_time, is_closed
                            )
                            VALUES (?, ?,
                                CASE WHEN ? = 1
                                    THEN TIME '08:00' END,
                                CASE WHEN ? = 1
                                    THEN TIME '17:00' END,
                                ? <> 1)
                            """, ids[2], day, day, day, day);
                }
            });

            var mvc = MockMvcBuilders.webAppContextSetup(context)
                    .apply(springSecurity())
                    .build();

            var csrf = mvc.perform(
                    get("/api/auth/csrf").secure(true)
            ).andReturn().getResponse();

            assertEquals(200, csrf.getStatus());

            var cookie = csrf.getCookie("__Host-XSRF-TOKEN");
            assertNotNull(cookie);

            var json = tools.jackson.databind.json.JsonMapper
                    .builder().build();

            String csrfToken = json.readTree(
                    csrf.getContentAsByteArray()
            ).get("token").asString();

            String bearer = tokens.issue(session).getTokenValue();

            String endpoint = "/api/admin/rooms/"
                    + ids[2] + "/operating-hours/1";

            var response = mvc.perform(
                    put(endpoint)
                            .secure(true)
                            .header("Authorization",
                                    "Bearer " + bearer)
                            .cookie(cookie)
                            .header("X-XSRF-TOKEN", csrfToken)
                            .contentType("application/json")
                            .content("{\"closed\":true}")
            ).andReturn().getResponse();

            assertEquals(409, response.getStatus(),
                    response.getContentAsString());

            assertEquals("ACTIVE_ROOM_REQUIRES_OPEN_DAY",
                    json.readTree(response.getContentAsByteArray())
                            .get("errorCode").asString());

            // ตรวจข้อมูลหลัง HTTP Transaction สิ้นสุดแล้ว
            assertFalse(jdbc.queryForObject("""
                    SELECT is_closed
                    FROM room_operating_hours
                    WHERE room_id = ? AND day_of_week = 1
                    """, Boolean.class, ids[2]));

            assertEquals("08:00:00", jdbc.queryForObject("""
                    SELECT open_time::TEXT
                    FROM room_operating_hours
                    WHERE room_id = ? AND day_of_week = 1
                    """, String.class, ids[2]));

            assertEquals(0L, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM audit_logs
                    WHERE module = 'M04'
                      AND entity_type = 'MEETING_ROOM'
                      AND entity_id = ?
                      AND event_type = 'ROOM_HOURS_UPDATED'
                      AND outcome = 'SUCCESS'
                    """, Long.class,
                    Long.toString(ids[2])).longValue());

            assertFalse(TransactionSynchronizationManager
                    .isActualTransactionActive());

        } finally {

            transaction().executeWithoutResult(status -> {

                if (ids[2] > 0) {
                    jdbc.update("""
                            DELETE FROM audit_logs
                            WHERE module = 'M04'
                              AND entity_type = 'MEETING_ROOM'
                              AND entity_id = ?
                            """, Long.toString(ids[2]));

                    jdbc.update("""
                            DELETE FROM room_operating_hours
                            WHERE room_id = ?
                            """, ids[2]);

                    jdbc.update("""
                            DELETE FROM meeting_rooms
                            WHERE id = ?
                            """, ids[2]);
                }

                if (ids[1] > 0) {
                    jdbc.update(
                            "DELETE FROM floors WHERE id = ?",
                            ids[1]);
                }

                if (ids[0] > 0) {
                    jdbc.update(
                            "DELETE FROM buildings WHERE id = ?",
                            ids[0]);
                }

                jdbc.update(
                        "DELETE FROM auth_sessions WHERE id = ?",
                        session.getId());
            });
        }
    }
}
