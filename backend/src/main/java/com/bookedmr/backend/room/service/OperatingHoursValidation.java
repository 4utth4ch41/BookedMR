package com.bookedmr.backend.room.service;

import java.time.LocalTime;

import com.bookedmr.backend.room.dto.OperatingHoursDtos.HoursRequest;

final class OperatingHoursValidation {

    private OperatingHoursValidation() {}

    static short day(Integer day) {

        if (day == null || day < 1 || day > 7) {
            throw RoomFailure.invalidInput();
        }

        return day.shortValue();
    }

    static HoursRequest validate(HoursRequest request) {

        if (request == null || request.closed() == null) {
            throw RoomFailure.invalidInput();
        }

        if (request.closed()) {

            if (request.openTime() != null
                    || request.closeTime() != null) {
                throw RoomFailure.invalidInput();
            }

            return request;
        }

        LocalTime open = request.openTime();
        LocalTime close = request.closeTime();

        if (!validSlot(open)
                || !validSlot(close)
                || !open.isBefore(close)) {

            throw RoomFailure.invalidInput();
        }

        return request;
    }

    private static boolean validSlot(LocalTime time) {

        return time != null
                && (time.getMinute() == 0
                    || time.getMinute() == 30)
                && time.getSecond() == 0
                && time.getNano() == 0;
    }
}
