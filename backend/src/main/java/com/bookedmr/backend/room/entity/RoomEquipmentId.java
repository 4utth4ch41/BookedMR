package com.bookedmr.backend.room.entity;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@EqualsAndHashCode
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomEquipmentId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "room_id", nullable = false)
    private Long roomId;

    @Column(name = "equipment_id", nullable = false)
    private Long equipmentId;
}
