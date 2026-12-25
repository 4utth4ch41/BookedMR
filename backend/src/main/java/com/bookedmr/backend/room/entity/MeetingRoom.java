package com.bookedmr.backend.room.entity;

import java.time.Instant;

import com.bookedmr.backend.location.entity.Floor;
import com.bookedmr.backend.location.enums.LocationStatus;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "meeting_rooms")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MeetingRoom {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Setter(AccessLevel.NONE)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "floor_id", nullable = false)
    private Floor floor;

    @Column(name = "code", nullable = false, length = 50)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "capacity", nullable = false)
    private Integer capacity;

    @Column(name = "description")
    private String description;

    @Column(name = "image_path", length = 500)
    private String imagePath;

    @Column(name = "display_order", nullable = false)
    private Integer displayOrder = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private LocationStatus status = LocationStatus.INACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // ห้องประชุมใหม่ต้องเริ่มต้นเป็น INACTIVE เสมอ
    public MeetingRoom(
            Floor floor,
            String code,
            String name,
            Integer capacity,
            String description,
            Integer displayOrder,
            Instant now
    ) {
        this.floor = floor;
        this.code = code;
        this.name = name;
        this.capacity = capacity;
        this.description = description;
        this.displayOrder = displayOrder == null ? 0 : displayOrder;
        this.status = LocationStatus.INACTIVE;
        this.createdAt = now;
        this.updatedAt = now;
    }
}
