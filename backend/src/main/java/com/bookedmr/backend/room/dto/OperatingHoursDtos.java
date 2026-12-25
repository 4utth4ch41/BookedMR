package com.bookedmr.backend.room.dto;

import java.time.LocalTime;

public final class OperatingHoursDtos {

    private OperatingHoursDtos() {}

    public enum HoursSource {
        GLOBAL,
        ROOM_OVERRIDE,
        UNCONFIGURED
    }

    public record HoursRequest(
            LocalTime openTime,
            LocalTime closeTime,
            Boolean closed
    ) {}

    public record HoursResponse(
            int dayOfWeek,
            LocalTime openTime,
            LocalTime closeTime,
            boolean closed,
            HoursSource source
    ) {}
}
