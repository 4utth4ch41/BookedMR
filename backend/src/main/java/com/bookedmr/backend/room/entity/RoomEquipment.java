package com.bookedmr.backend.room.entity;

import java.time.Instant;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "room_equipment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomEquipment {

    @EmbeddedId
    private RoomEquipmentId id;

    @MapsId("roomId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private MeetingRoom room;

    @MapsId("equipmentId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "equipment_id", nullable = false)
    private Equipment equipment;

    @Setter
    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Setter
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public RoomEquipment(
            MeetingRoom room,
            Equipment equipment,
            Integer quantity,
            Instant now
    ) {
        this.id = new RoomEquipmentId(
                room.getId(),
                equipment.getId()
        );

        this.room = room;
        this.equipment = equipment;
        this.quantity = quantity;
        this.createdAt = now;
        this.updatedAt = now;
    }
}
