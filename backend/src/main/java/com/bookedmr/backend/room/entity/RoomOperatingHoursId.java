package com.bookedmr.backend.room.entity;

import java.io.Serializable;

import jakarta.persistence.*;
import lombok.*;

@Embeddable
@Getter
@EqualsAndHashCode
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomOperatingHoursId implements Serializable {

    @Column(name = "room_id")
    private Long roomId;

    @Column(name = "day_of_week")
    private Short dayOfWeek;
}
