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
class RoomConcurrencyIT {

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

    // CON-01: Shared Lock ถือพร้อมกันได้
    @Test
    void sharedScheduleLocksAreCompatible() throws Exception {
        var tx = transaction();

        try (var pool = Executors.newSingleThreadExecutor()) {
            tx.executeWithoutResult(owner -> {
                owner.setRollbackOnly();
                configureTimeouts();

                scheduleLock.lockShared();

                var contender = pool.submit(() ->
                        tx.executeWithoutResult(other -> {
                            other.setRollbackOnly();
                            configureTimeouts();

                            scheduleLock.lockShared();
                        })
                );

                assertDoesNotThrow(() ->
                        contender.get(8, TimeUnit.SECONDS)
                );
            });
        }
    }

    // CON-02: Exclusive Lock ไม่สามารถแทรก Shared Lock
    @Test
    void exclusiveScheduleLockContendsWithSharedLock()
            throws Exception {

        var tx = transaction();

        try (var pool = Executors.newSingleThreadExecutor()) {
            tx.executeWithoutResult(owner -> {
                owner.setRollbackOnly();
                configureTimeouts();

                scheduleLock.lockShared();

                var contender = pool.submit(() ->
                        tx.executeWithoutResult(other -> {
                            other.setRollbackOnly();
                            configureTimeouts();

                            scheduleLock.lockExclusive();
                        })
                );

                var failure = assertThrows(
                        ExecutionException.class,
                        () -> contender.get(8, TimeUnit.SECONDS)
                );

                assertSqlState(failure, "55P03");
            });
        }
    }

    // CON-03: Transaction-scoped Lock ถูกปล่อย
    // ทั้งเมื่อ Commit และ Rollback
    @Test
    void scheduleLocksReleaseAfterTransactionEnds()
            throws Exception {

        var tx = transaction();

        try (var pool = Executors.newSingleThreadExecutor()) {

            for (boolean rollback : new boolean[]{false, true}) {

                tx.executeWithoutResult(owner -> {
                    configureTimeouts();

                    scheduleLock.lockExclusive();

                    if (rollback) {
                        owner.setRollbackOnly();
                    }
                });

                var contender = pool.submit(() ->
                        tx.executeWithoutResult(other -> {
                            other.setRollbackOnly();
                            configureTimeouts();

                            scheduleLock.lockExclusive();
                        })
                );

                contender.get(8, TimeUnit.SECONDS);
            }
        }
    }

    // สร้างข้อมูลจำลองภายใน Transaction ของแต่ละ Thread
    private long createFloorFixture(String tag) {

        Long buildingId = jdbc.queryForObject("""
                INSERT INTO buildings (code, name, status)
                VALUES (?, 'Concurrency Test Building', 'ACTIVE')
                RETURNING id
                """, Long.class, "CB-" + tag);

        return jdbc.queryForObject("""
                INSERT INTO floors (
                    building_id, code, name, status
                )
                VALUES (?, 'F1', 'Concurrency Test Floor', 'ACTIVE')
                RETURNING id
                """, Long.class, buildingId);
    }

    private void insertRoom(long floorId, String code) {
        jdbc.update("""
                INSERT INTO meeting_rooms (
                    floor_id, code, name, capacity, status
                )
                VALUES (?, ?, 'Concurrency Test Room', 10, 'INACTIVE')
                """, floorId, code);
    }

    // CON-04: รหัสห้องเดียวกันจากคนละ Transaction
    // และคนละอาคาร ต้องแข่งขันบน Global Unique Index
    @Test
    void concurrentRoomCodesContendOnUniqueIndex()
            throws Exception {

        String tag = UUID.randomUUID().toString()
                .substring(0, 12)
                .toUpperCase(Locale.ROOT);

        String code = "CR-" + tag;

        var tx = transaction();

        try (var pool = Executors.newSingleThreadExecutor()) {

            tx.executeWithoutResult(owner -> {
                owner.setRollbackOnly();
                configureTimeouts();

                long firstFloor = createFloorFixture(tag + "-A");

                insertRoom(firstFloor, code);

                var contender = pool.submit(() ->
                        tx.executeWithoutResult(other -> {
                            other.setRollbackOnly();
                            configureTimeouts();

                            long secondFloor =
                                    createFloorFixture(tag + "-B");

                            insertRoom(secondFloor, code);
                        })
                );

                var failure = assertThrows(
                        ExecutionException.class,
                        () -> contender.get(8, TimeUnit.SECONDS)
                );

                assertSqlState(failure, "55P03");
            });
        }

        // ตรวจว่า Unique Constraint ปฏิเสธข้อมูลซ้ำจริง
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            configureTimeouts();

            long firstFloor = createFloorFixture(tag + "-C");
            long secondFloor = createFloorFixture(tag + "-D");

            insertRoom(firstFloor, code);

            var failure = assertThrows(
                    org.springframework.dao.DataIntegrityViolationException.class,
                    () -> insertRoom(secondFloor, code)
            );

            assertSqlState(failure, "23505");
        });

        // ยืนยันว่าไม่มี Room Fixture ตกค้าง
        assertEquals(0L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM meeting_rooms
                WHERE code = ?
                """, Long.class, code).longValue());

        // ยืนยันว่าไม่มี Building Fixture ตกค้าง
        assertEquals(0L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM buildings
                WHERE code IN (?, ?, ?, ?)
                """, Long.class,
                "CB-" + tag + "-A",
                "CB-" + tag + "-B",
                "CB-" + tag + "-C",
                "CB-" + tag + "-D"
        ).longValue());
    }

    // TX-01: HTTP Request ไม่มี Outer Test Transaction
    @Test
    void roomReadEndpointsWorkWithoutOuterTransaction()
            throws Exception {

        assertFalse(
                TransactionSynchronizationManager
                        .isActualTransactionActive()
        );

        var mvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        Long adminId = jdbc.queryForObject("""
                SELECT id FROM users
                WHERE role = 'ADMIN' AND status = 'ACTIVE'
                ORDER BY id LIMIT 1
                """, Long.class);

        var session = sessions.save(
                new AuthSession(adminId, Instant.now())
        );

        try {
            String bearer = tokens.issue(session).getTokenValue();

            var list = mvc.perform(
                    get("/api/admin/rooms")
                            .secure(true)
                            .header("Authorization", "Bearer " + bearer)
            ).andReturn().getResponse();

            assertEquals(200, list.getStatus(),
                    list.getContentAsString());

            var detail = mvc.perform(
                    get("/api/admin/rooms/" + Long.MAX_VALUE)
                            .secure(true)
                            .header("Authorization", "Bearer " + bearer)
            ).andReturn().getResponse();

            assertEquals(404, detail.getStatus(),
                    detail.getContentAsString());

            assertFalse(
                    TransactionSynchronizationManager
                            .isActualTransactionActive()
            );

        } finally {
            // ลบเฉพาะ Session ที่ Test นี้สร้างขึ้น
            jdbc.update("""
                    DELETE FROM auth_sessions
                    WHERE id = ?
                    """, session.getId());
        }

        assertEquals(0L, jdbc.queryForObject("""
                SELECT COUNT(*) FROM auth_sessions
                WHERE id = ?
                """, Long.class, session.getId()).longValue());
    }
}
