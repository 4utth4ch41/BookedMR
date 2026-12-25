package com.bookedmr.backend.room.service;

import java.sql.Timestamp;
import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class OperatingHoursProtection {

    private final JdbcTemplate jdbc;

    @Transactional(propagation = Propagation.MANDATORY)
    public void verify(
            Long roomId,
            short day,
            Instant now
    ) {


        Long conflicts = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM bookings b
                LEFT JOIN room_operating_hours r
                  ON r.room_id = b.room_id
                 AND r.day_of_week = ?
                LEFT JOIN default_operating_hours g
                  ON g.day_of_week = ?
                WHERE b.status = 'CONFIRMED'
                  AND b.end_at > ?
                  AND (CAST(? AS BIGINT) IS NULL
                       OR b.room_id = ?)
                  AND EXTRACT(ISODOW FROM b.booking_date) = ?
                  AND (
                      COALESCE(
                          r.is_closed,
                          g.is_closed,
                          TRUE
                      )
                      OR
                      (b.start_at AT TIME ZONE
                          'Asia/Bangkok')::TIME
                          < COALESCE(r.open_time, g.open_time)
                      OR
                      (b.end_at AT TIME ZONE
                          'Asia/Bangkok')::TIME
                          > COALESCE(r.close_time, g.close_time)
                  )
                """,
                Long.class,
                day,
                day,
                Timestamp.from(now),
                roomId,
                roomId,
                day
        );

        if (conflicts != null && conflicts > 0) {

            throw RoomFailure.bookingConflict(
                    "OPERATING_HOURS_BOOKING_CONFLICT",
                    conflicts
            );
        }

        Long unavailableRooms = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM meeting_rooms m
                WHERE m.status = 'ACTIVE'
                  AND (CAST(? AS BIGINT) IS NULL
                       OR m.id = ?)
                  AND NOT EXISTS (
                      SELECT 1
                      FROM generate_series(1, 7)
                           AS d(day_of_week)
                      LEFT JOIN default_operating_hours g
                        ON g.day_of_week = d.day_of_week
                      LEFT JOIN room_operating_hours r
                        ON r.room_id = m.id
                       AND r.day_of_week = d.day_of_week
                      WHERE COALESCE(
                          r.is_closed,
                          g.is_closed,
                          TRUE
                      ) = FALSE
                  )
                """,
                Long.class,
                roomId,
                roomId
        );

        if (unavailableRooms != null
                && unavailableRooms > 0) {

            throw RoomFailure.conflict(
                    "ACTIVE_ROOM_REQUIRES_OPEN_DAY"
            );
        }
    }
}
