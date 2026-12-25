package com.bookedmr.backend.room.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.room.entity.MeetingRoom;
import com.bookedmr.backend.location.enums.LocationStatus;

import jakarta.persistence.LockModeType;

public interface MeetingRoomRepository
        extends JpaRepository<MeetingRoom, Long> {

    // Lock ห้องประชุมก่อนแก้ไขข้อมูลสำคัญ
    @Transactional(propagation = Propagation.MANDATORY)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM MeetingRoom r WHERE r.id = :id")
    Optional<MeetingRoom> findLockedById(
            @Param("id") Long id);

    // ตรวจสอบรหัสห้องซ้ำทั้งระบบ รวมถึงห้อง INACTIVE
    @Query("""
        SELECT COUNT(r) > 0
        FROM MeetingRoom r
        WHERE UPPER(TRIM(r.code)) = UPPER(TRIM(:code))
        """)
    boolean existsByCodeIgnoreCase(
            @Param("code") String code);

    // ตรวจสอบรหัสซ้ำโดยไม่นับห้องที่กำลังแก้ไข
    @Query("""
        SELECT COUNT(r) > 0
        FROM MeetingRoom r
        WHERE UPPER(TRIM(r.code)) = UPPER(TRIM(:code))
          AND r.id <> :excludeId
        """)
    boolean existsByCodeIgnoreCaseAndIdNot(
            @Param("code") String code,
            @Param("excludeId") Long excludeId);

    // ค้นหาและแบ่งหน้ารายการห้องประชุม
    @Query("""
        SELECT r FROM MeetingRoom r
        WHERE (:pattern IS NULL
               OR LOWER(r.code) LIKE :pattern ESCAPE '!'
               OR LOWER(r.name) LIKE :pattern ESCAPE '!')
          AND (:buildingId IS NULL
               OR r.floor.building.id = :buildingId)
          AND (:floorId IS NULL
               OR r.floor.id = :floorId)
          AND (:status IS NULL OR r.status = :status)
          AND (:minCapacity IS NULL
               OR r.capacity >= :minCapacity)
          AND (:equipmentId IS NULL OR EXISTS (
              SELECT re FROM RoomEquipment re
              WHERE re.id.roomId = r.id
                AND re.id.equipmentId = :equipmentId
          ))
        """)
    Page<MeetingRoom> search(
            @Param("pattern") String pattern,
            @Param("buildingId") Long buildingId,
            @Param("floorId") Long floorId,
            @Param("status") LocationStatus status,
            @Param("minCapacity") Integer minCapacity,
            @Param("equipmentId") Long equipmentId,
            Pageable pageable);

    // ตรวจสอบรายการจองที่กำลังดำเนินอยู่หรืออยู่ในอนาคต
    @Query(value = """
        SELECT COUNT(*) FROM bookings
        WHERE room_id = :roomId
          AND status = 'CONFIRMED'
          AND end_at > :now
        """, nativeQuery = true)
    long countActiveBookings(
            @Param("roomId") Long roomId,
            @Param("now") Instant now);

    // ตรวจสอบประวัติการจองทุกสถานะก่อนย้ายห้อง
    @Query(value = """
        SELECT COUNT(*) FROM bookings
        WHERE room_id = :roomId
        """, nativeQuery = true)
    long countBookingHistory(
            @Param("roomId") Long roomId);

    // ตรวจสอบผลกระทบจากการลดความจุห้อง
    @Query(value = """
        SELECT COUNT(*) FROM bookings
        WHERE room_id = :roomId
          AND status = 'CONFIRMED'
          AND end_at > :now
          AND participant_count > :newCapacity
        """, nativeQuery = true)
    long countCapacityConflicts(
            @Param("roomId") Long roomId,
            @Param("newCapacity") Integer newCapacity,
            @Param("now") Instant now);

    // นับจำนวนวันเปิดให้บริการจริง
    // Room Override มีสิทธิ์เหนือ Global Hours
    // หากไม่มีการตั้งค่าทั้งสองระดับ ถือว่าปิดบริการ
    @Query(value = """
        SELECT COUNT(*)
        FROM generate_series(1, 7) AS d(day_of_week)
        LEFT JOIN default_operating_hours g
          ON g.day_of_week = d.day_of_week
        LEFT JOIN room_operating_hours r
          ON r.room_id = :roomId
         AND r.day_of_week = d.day_of_week
        WHERE COALESCE(r.is_closed, g.is_closed, TRUE) = FALSE
        """, nativeQuery = true)
    long countEffectiveOpenDays(
            @Param("roomId") Long roomId);
}
