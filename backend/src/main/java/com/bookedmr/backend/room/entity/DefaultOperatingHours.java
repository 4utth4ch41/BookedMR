package com.bookedmr.backend.room.entity;

import java.time.Instant;
import java.time.LocalTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "default_operating_hours")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DefaultOperatingHours {

    @Id
    @Column(name = "day_of_week", nullable = false)
    private Short dayOfWeek;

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

    public DefaultOperatingHours(Short dayOfWeek) {
        this.dayOfWeek = dayOfWeek;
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
