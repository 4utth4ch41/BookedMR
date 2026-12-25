package com.bookedmr.backend.room.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import com.bookedmr.backend.room.entity.RoomUnavailability;

public interface RoomUnavailabilityRepository
        extends JpaRepository<RoomUnavailability, Long> {

    Page<RoomUnavailability> findAllByRoomId(
            Long roomId,
            Pageable pageable);

    Optional<RoomUnavailability> findByIdAndRoomId(
            Long id,
            Long roomId);

    @Query("""
        SELECT COUNT(u)
        FROM RoomUnavailability u
        WHERE u.room.id = :roomId
          AND u.revokedAt IS NULL
          AND u.startAt < :endAt
          AND u.endAt > :startAt
          AND (:excludeId IS NULL OR u.id <> :excludeId)
        """)
    long countOverlaps(
            @Param("roomId") Long roomId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt,
            @Param("excludeId") Long excludeId);

    @Query(value = """
        SELECT COUNT(*)
        FROM bookings
        WHERE room_id = :roomId
          AND status = 'CONFIRMED'
          AND end_at > :now
          AND start_at < :endAt
          AND end_at > :startAt
        """, nativeQuery = true)
    long countBookingConflicts(
            @Param("roomId") Long roomId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt,
            @Param("now") Instant now);
}
