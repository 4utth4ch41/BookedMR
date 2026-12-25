package com.bookedmr.backend.room.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.bookedmr.backend.room.entity.DefaultOperatingHours;

public interface DefaultOperatingHoursRepository
        extends JpaRepository<DefaultOperatingHours, Short> {
}
