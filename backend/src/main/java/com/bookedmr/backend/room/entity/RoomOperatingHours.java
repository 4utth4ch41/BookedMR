package com.bookedmr.backend.room.entity;

import java.time.Instant;
import java.time.LocalTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "room_operating_hours")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomOperatingHours {

    @EmbeddedId
    private RoomOperatingHoursId id;

    @MapsId("roomId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private MeetingRoom room;

    @Column(name = "open_time")
    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    private LocalTime openTime;

    @Column(name = "close_time")
    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    private LocalTime closeTime;

    @Column(name = "is_closed", nullable = false)
    private boolean closed;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public RoomOperatingHours(
            MeetingRoom room,
            Short dayOfWeek
    ) {
        this.room = room;
        this.id = new RoomOperatingHoursId(
                room.getId(), dayOfWeek);
    }

    public void configure(
            LocalTime openTime,
            LocalTime closeTime,
            boolean closed,
            Instant now
    ) {
        this.openTime = openTime;
        this.closeTime = closeTime;
        this.closed = closed;
        this.updatedAt = now;
    }
}
