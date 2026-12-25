package com.bookedmr.backend.location.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.bookedmr.backend.location.entity.Building;
import com.bookedmr.backend.location.enums.LocationStatus;

import jakarta.persistence.LockModeType;

public interface BuildingRepository extends JpaRepository<Building, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Building b WHERE b.id = :id")
    Optional<Building> findLockedById(@Param("id") Long id);

    @Query("""
            SELECT COUNT(b) > 0 FROM Building b
            WHERE UPPER(TRIM(b.code)) = UPPER(TRIM(:code))
            """)
    boolean existsByCodeIgnoreCase(@Param("code") String code);

    @Query("""
            SELECT COUNT(b) > 0 FROM Building b
            WHERE UPPER(TRIM(b.code)) = UPPER(TRIM(:code))
              AND b.id <> :excludeId
            """)
    boolean existsByCodeIgnoreCaseAndIdNot(@Param("code") String code, @Param("excludeId") Long excludeId);

    @Query("""
            SELECT b FROM Building b
            WHERE (:status IS NULL OR b.status = :status)
              AND (:pattern IS NULL
                   OR LOWER(b.code) LIKE :pattern
                   OR LOWER(b.name) LIKE :pattern)
            ORDER BY b.displayOrder ASC, b.code ASC, b.id ASC
            """)
    List<Building> search(@Param("pattern") String pattern, @Param("status") LocationStatus status);

    @Query(value = "SELECT COUNT(*) FROM floors WHERE building_id = :buildingId", nativeQuery = true)
    long countFloors(@Param("buildingId") Long buildingId);

    // Lock order: users -> schedule gate (when required) -> buildings -> floors -> rooms -> equipment -> bookings.
    @Query(value = "SELECT id FROM floors WHERE building_id = :buildingId ORDER BY id FOR UPDATE", nativeQuery = true)
    List<Long> lockFloorIds(@Param("buildingId") Long buildingId);

    @Query(value = """
            SELECT r.id FROM meeting_rooms r
            JOIN floors f ON f.id = r.floor_id
            WHERE f.building_id = :buildingId
            ORDER BY r.id FOR UPDATE OF r
            """, nativeQuery = true)
    List<Long> lockRoomIds(@Param("buildingId") Long buildingId);

    @Query(value = """
            SELECT COUNT(*) FROM bookings b
            JOIN meeting_rooms r ON r.id = b.room_id
            JOIN floors f ON f.id = r.floor_id
            WHERE f.building_id = :buildingId
              AND b.status = 'CONFIRMED'
              AND b.end_at > :now
            """, nativeQuery = true)
    long countActiveBookings(@Param("buildingId") Long buildingId, @Param("now") Instant now);
}
