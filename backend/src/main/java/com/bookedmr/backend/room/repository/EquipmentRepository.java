package com.bookedmr.backend.room.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bookedmr.backend.location.enums.LocationStatus;
import com.bookedmr.backend.room.entity.Equipment;

import jakarta.persistence.LockModeType;

public interface EquipmentRepository
        extends JpaRepository<Equipment, Long> {

    @Transactional(propagation = Propagation.MANDATORY)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Equipment e WHERE e.id = :id")
    Optional<Equipment> findLockedById(
            @Param("id") Long id);

    @Query("""
        SELECT COUNT(e) > 0
        FROM Equipment e
        WHERE UPPER(TRIM(e.code)) = UPPER(TRIM(:code))
        """)
    boolean existsByCodeIgnoreCase(
            @Param("code") String code);

    @Query("""
        SELECT COUNT(e) > 0
        FROM Equipment e
        WHERE UPPER(TRIM(e.code)) = UPPER(TRIM(:code))
          AND e.id <> :excludeId
        """)
    boolean existsByCodeIgnoreCaseAndIdNot(
            @Param("code") String code,
            @Param("excludeId") Long excludeId);

    @Query("""
        SELECT COUNT(e) > 0
        FROM Equipment e
        WHERE LOWER(TRIM(e.name)) = LOWER(TRIM(:name))
        """)
    boolean existsByNameIgnoreCase(
            @Param("name") String name);

    @Query("""
        SELECT COUNT(e) > 0
        FROM Equipment e
        WHERE LOWER(TRIM(e.name)) = LOWER(TRIM(:name))
          AND e.id <> :excludeId
        """)
    boolean existsByNameIgnoreCaseAndIdNot(
            @Param("name") String name,
            @Param("excludeId") Long excludeId);

    @Query("""
        SELECT e FROM Equipment e
        WHERE (:pattern IS NULL
               OR LOWER(e.code) LIKE :pattern ESCAPE '!'
               OR LOWER(e.name) LIKE :pattern ESCAPE '!')
          AND (:status IS NULL OR e.status = :status)
        """)
    Page<Equipment> search(
            @Param("pattern") String pattern,
            @Param("status") LocationStatus status,
            Pageable pageable);
}
