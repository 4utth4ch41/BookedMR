package com.bookedmr.backend.location.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.bookedmr.backend.location.entity.Floor;
import com.bookedmr.backend.location.enums.LocationStatus;

import jakarta.persistence.LockModeType;

public interface FloorRepository extends JpaRepository<Floor, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Floor f WHERE f.id = :id")
    Optional<Floor> findLockedById(@Param("id") Long id);

    @Query("""
            SELECT COUNT(f) > 0 FROM Floor f
            WHERE f.building.id = :buildingId
              AND UPPER(TRIM(f.code)) = UPPER(TRIM(:code))
            """)
    boolean existsByBuildingIdAndCodeIgnoreCase(@Param("buildingId") Long buildingId, @Param("code") String code);

    @Query("""
            SELECT COUNT(f) > 0 FROM Floor f
            WHERE f.building.id = :buildingId
              AND UPPER(TRIM(f.code)) = UPPER(TRIM(:code))
              AND f.id <> :excludeId
            """)
    boolean existsByBuildingIdAndCodeIgnoreCaseAndIdNot(
            @Param("buildingId") Long buildingId,
            @Param("code") String code,
            @Param("excludeId") Long excludeId
    );

    @Query("""
            SELECT f FROM Floor f
            JOIN FETCH f.building
            WHERE f.building.id = :buildingId
              AND (:status IS NULL OR f.status = :status)
              AND (:pattern IS NULL
                   OR LOWER(f.code) LIKE :pattern
                   OR LOWER(f.name) LIKE :pattern)
            ORDER BY f.displayOrder ASC, f.code ASC, f.id ASC
            """)
    List<Floor> search(
            @Param("buildingId") Long buildingId,
            @Param("pattern") String pattern,
            @Param("status") LocationStatus status
    );

    // Lock order: users -> schedule gate (when required) -> buildings -> floors -> rooms -> equipment -> bookings.
    @Query(value = "SELECT id FROM buildings WHERE id = (SELECT building_id FROM floors WHERE id = :floorId) FOR SHARE",
            nativeQuery = true)
    Optional<Long> lockParentBuildingShare(@Param("floorId") Long floorId);

    @Query(value = "SELECT id FROM meeting_rooms WHERE floor_id = :floorId ORDER BY id FOR UPDATE", nativeQuery = true)
    List<Long> lockRoomIds(@Param("floorId") Long floorId);

    @Query(value = """
            SELECT COUNT(*) FROM bookings b
            JOIN meeting_rooms r ON r.id = b.room_id
            WHERE r.floor_id = :floorId
              AND b.status = 'CONFIRMED'
              AND b.end_at > :now
            """, nativeQuery = true)
    long countActiveBookings(@Param("floorId") Long floorId, @Param("now") Instant now);
}
