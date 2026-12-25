package com.bookedmr.backend.room.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class RoomScheduleLock {

    private final JdbcTemplate jdbc;

    // Reserved advisory lock namespace for BookedMR room schedules.
    private static final int NAMESPACE = 42004;
    private static final int SCHEDULE_KEY = 1;

    // ใช้สำหรับสร้าง แก้ไข ย้าย เปิดห้อง และการจองในอนาคต
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockShared() {
        jdbc.query(
            "SELECT pg_advisory_xact_lock_shared(?, ?)",
            ps -> {
                ps.setInt(1, NAMESPACE);
                ps.setInt(2, SCHEDULE_KEY);
            },
            rs -> {
                return null;
            }
        );
    }

    // ใช้สำหรับแก้ไขเวลาเปิดให้บริการส่วนกลางใน ROOM-06
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockExclusive() {
        jdbc.query(
            "SELECT pg_advisory_xact_lock(?, ?)",
            ps -> {
                ps.setInt(1, NAMESPACE);
                ps.setInt(2, SCHEDULE_KEY);
            },
            rs -> {
                return null;
            }
        );
    }
}
