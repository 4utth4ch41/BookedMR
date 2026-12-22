package com.bookedmr.backend.audit.entity;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

import com.bookedmr.backend.audit.enums.AuditModule;
import com.bookedmr.backend.audit.enums.AuditOutcome;

class AuditLogTests {

    private static final Instant NOW =
            Instant.parse("2026-12-22T03:00:00Z");

    private AuditLog newAuditLog() {
        return new AuditLog(
                1L,
                AuditModule.M01,
                "LOGIN_SUCCESS",
                "USER",
                "1",
                AuditOutcome.SUCCESS,
                Map.of("failedAttempts", 0),
                NOW
        );
    }

    // TC-01
    @Test
    void shouldInitializeAuditLog() {
        var log = newAuditLog();

        assertNull(log.getId());
        assertEquals(1L, log.getActorUserId());
        assertEquals(AuditModule.M01, log.getModule());
        assertEquals("LOGIN_SUCCESS", log.getEventType());
        assertEquals("USER", log.getEntityType());
        assertEquals("1", log.getEntityId());
        assertEquals(AuditOutcome.SUCCESS, log.getOutcome());
        assertEquals(NOW, log.getCreatedAt());

        assertEquals(
                0,
                log.getMetadata().get("failedAttempts")
        );
    }

    // TC-02
    @Test
    void shouldAllowNullActor() {
        var log = new AuditLog(
                null,
                AuditModule.SYSTEM,
                "ADMIN_BOOTSTRAP",
                "USER",
                "1",
                AuditOutcome.SUCCESS,
                null,
                NOW
        );

        assertNull(log.getActorUserId());
    }

    // TC-03
    @Test
    void shouldAllowNullEntityType() {
        var log = new AuditLog(
                1L,
                AuditModule.M01,
                "LOGIN_FAILED",
                null,
                null,
                AuditOutcome.FAILURE,
                null,
                NOW
        );

        assertNull(log.getEntityType());
    }

    // TC-04
    @Test
    void shouldAllowNullEntityId() {
        var log = new AuditLog(
                null,
                AuditModule.M01,
                "LOGIN_FAILED",
                "USER",
                null,
                AuditOutcome.FAILURE,
                null,
                NOW
        );

        assertNull(log.getEntityId());
    }

    // TC-05
    @Test
    void shouldAllowNullMetadata() {
        var log = new AuditLog(
                1L,
                AuditModule.M01,
                "LOGOUT",
                "USER",
                "1",
                AuditOutcome.SUCCESS,
                null,
                NOW
        );

        assertNull(log.getMetadata());
    }

    // TC-06
    @Test
    void shouldRejectNullModule() {
        assertThrows(
                NullPointerException.class,
                () -> new AuditLog(
                        1L,
                        null,
                        "LOGIN_SUCCESS",
                        "USER",
                        "1",
                        AuditOutcome.SUCCESS,
                        null,
                        NOW
                )
        );
    }

    // TC-07
    @Test
    void shouldRejectNullOutcome() {
        assertThrows(
                NullPointerException.class,
                () -> new AuditLog(
                        1L,
                        AuditModule.M01,
                        "LOGIN_SUCCESS",
                        "USER",
                        "1",
                        null,
                        null,
                        NOW
                )
        );
    }

    // TC-08
    @Test
    void shouldRejectInvalidEventType() {
        for (String value : new String[]{
                null, "", " ", "a".repeat(81)
        }) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new AuditLog(
                            1L,
                            AuditModule.M01,
                            value,
                            "USER",
                            "1",
                            AuditOutcome.SUCCESS,
                            null,
                            NOW
                    )
            );
        }
    }

    // TC-09
    @Test
    void shouldRejectInvalidEntityType() {
        for (String value : new String[]{
                "", " ", "a".repeat(51)
        }) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new AuditLog(
                            1L,
                            AuditModule.M01,
                            "LOGIN_SUCCESS",
                            value,
                            "1",
                            AuditOutcome.SUCCESS,
                            null,
                            NOW
                    )
            );
        }
    }

    // TC-10
    @Test
    void shouldRejectInvalidEntityId() {
        for (String value : new String[]{
                "", " ", "a".repeat(101)
        }) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new AuditLog(
                            1L,
                            AuditModule.M01,
                            "LOGIN_SUCCESS",
                            "USER",
                            value,
                            AuditOutcome.SUCCESS,
                            null,
                            NOW
                    )
            );
        }
    }

    // TC-11
    @Test
    void shouldRejectNullTimestamp() {
        assertThrows(
                NullPointerException.class,
                () -> new AuditLog(
                        1L,
                        AuditModule.M01,
                        "LOGIN_SUCCESS",
                        "USER",
                        "1",
                        AuditOutcome.SUCCESS,
                        null,
                        null
                )
        );
    }

    // TC-12
    @Test
    void shouldTruncateTimestampToMicroseconds() {
        var timestamp = Instant.parse(
                "2026-12-22T03:00:00.123456789Z"
        );

        var log = new AuditLog(
                1L,
                AuditModule.M01,
                "LOGIN_SUCCESS",
                "USER",
                "1",
                AuditOutcome.SUCCESS,
                null,
                timestamp
        );

        assertEquals(
                Instant.parse(
                        "2026-12-22T03:00:00.123456Z"
                ),
                log.getCreatedAt()
        );
    }

    // TC-13
    @Test
    void shouldDefensivelyCopyInputMetadata() {
        Map<String, Object> metadata =
                new LinkedHashMap<>();

        metadata.put("failedAttempts", 1);

        var log = new AuditLog(
                1L,
                AuditModule.M01,
                "LOGIN_FAILED",
                "USER",
                "1",
                AuditOutcome.FAILURE,
                metadata,
                NOW
        );

        metadata.put("failedAttempts", 5);
        metadata.put("unexpectedField", true);

        assertEquals(
                1,
                log.getMetadata().get("failedAttempts")
        );

        assertFalse(
                log.getMetadata().containsKey("unexpectedField")
        );
    }

    // TC-14
    @Test
    void shouldProtectMetadataFromExternalModification() {
        var log = newAuditLog();

        assertThrows(
                UnsupportedOperationException.class,
                () -> log.getMetadata().put(
                        "failedAttempts", 5
                )
        );

        assertEquals(
                0,
                log.getMetadata().get("failedAttempts")
        );
    }

    // TC-15
    @Test
    void shouldSupportAllModulesAndOutcomes() {

        assertEquals(9, AuditModule.values().length);
        assertEquals(3, AuditOutcome.values().length);

        for (AuditModule module : AuditModule.values()) {
            for (AuditOutcome outcome : AuditOutcome.values()) {

                var log = new AuditLog(
                        null,
                        module,
                        "TEST_EVENT",
                        null,
                        null,
                        outcome,
                        null,
                        NOW
                );

                assertEquals(module, log.getModule());
                assertEquals(outcome, log.getOutcome());
            }
        }
    }
}