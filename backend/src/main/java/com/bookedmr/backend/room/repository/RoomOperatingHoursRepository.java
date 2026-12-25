package com.bookedmr.backend.room.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.bookedmr.backend.room.entity.RoomOperatingHours;
import com.bookedmr.backend.room.entity.RoomOperatingHoursId;

public interface RoomOperatingHoursRepository
        extends JpaRepository<
                RoomOperatingHours,
                RoomOperatingHoursId> {

    List<RoomOperatingHours> findAllByIdRoomIdOrderByIdDayOfWeek(
            Long roomId);
}
