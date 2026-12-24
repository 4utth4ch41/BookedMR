package com.bookedmr.backend.booking.service;

import java.time.Instant;
import java.sql.Timestamp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class BookingCancellationService {

    private final JdbcTemplate jdbc;

    // ผู้เรียกต้อง Lock บัญชีเจ้าของรายการจองก่อนเสมอ
    // ยกเลิกเฉพาะรายการ CONFIRMED ที่ยังไม่ถึงเวลาเริ่ม
    // บันทึก Booking History ภายใน Transaction เดียวกัน
    public int cancelFutureBookings(
            Long userId,
            Long actorId,
            String reason,
            Instant now
    ) {

        Timestamp timestamp = Timestamp.from(now);

        return jdbc.update("""
            with cancelled as (
                update public.bookings
                set status = 'CANCELLED',
                    cancelled_at = ?,
                    cancelled_by = ?,
                    cancellation_reason = ?,
                    updated_at = ?,
                    version = version + 1
                where user_id = ?
                  and status = 'CONFIRMED'
                  and start_at > ?
                returning id
            )
            insert into public.booking_history (
                booking_id,
                changed_by,
                action,
                previous_data,
                new_data,
                reason,
                created_at
            )
            select
                id,
                ?,
                'AUTO_CANCELLED',
                jsonb_build_object('status', 'CONFIRMED'),
                jsonb_build_object('status', 'CANCELLED'),
                ?,
                ?
            from cancelled
            """,
            timestamp,
            actorId,
            reason,
            timestamp,
            userId,
            timestamp,
            actorId,
            reason,
            timestamp
        );
    }
}
