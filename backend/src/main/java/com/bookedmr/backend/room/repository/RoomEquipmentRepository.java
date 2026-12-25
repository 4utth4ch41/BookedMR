package com.bookedmr.backend.room.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.room.entity.RoomEquipment;
import com.bookedmr.backend.room.entity.RoomEquipmentId;

import jakarta.persistence.LockModeType;

public interface RoomEquipmentRepository
        extends JpaRepository<RoomEquipment, RoomEquipmentId> {

    // เรียกหลังจาก Lock MeetingRoom และ Equipment แล้ว
    @Transactional(propagation = Propagation.MANDATORY)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT re FROM RoomEquipment re
        WHERE re.id.roomId = :roomId
          AND re.id.equipmentId = :equipmentId
        """)
    Optional<RoomEquipment> findLockedAssignment(
            @Param("roomId") Long roomId,
            @Param("equipmentId") Long equipmentId);

    // Admin เห็นอุปกรณ์ทุกสถานะ
    @Query("""
        SELECT re FROM RoomEquipment re
        JOIN FETCH re.equipment e
        WHERE re.id.roomId = :roomId
        ORDER BY e.code ASC, e.id ASC
        """)
    List<RoomEquipment> findAllByRoomId(
            @Param("roomId") Long roomId);

    // รองรับการแสดงเฉพาะอุปกรณ์ ACTIVE สำหรับ Employee
    @Query("""
        SELECT re FROM RoomEquipment re
        JOIN FETCH re.equipment e
        WHERE re.id.roomId = :roomId
          AND e.status = :status
        ORDER BY e.code ASC, e.id ASC
        """)
    List<RoomEquipment> findAllByRoomIdAndEquipmentStatus(
            @Param("roomId") Long roomId,
            @Param("status") LocationStatus status);

    @Query("""
        SELECT COUNT(re)
        FROM RoomEquipment re
        WHERE re.id.equipmentId = :equipmentId
        """)
    long countAssignedRooms(
            @Param("equipmentId") Long equipmentId);
}
