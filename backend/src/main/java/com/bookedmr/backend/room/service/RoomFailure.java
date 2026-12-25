package com.bookedmr.backend.room.service;

import com.bookedmr.backend.common.ApiStatus;

public final class RoomFailure extends RuntimeException {

    public final ApiStatus status;
    public final String errorCode;
    public final Long activeBookingCount;

    public RoomFailure(
            ApiStatus status,
            String errorCode,
            Long activeBookingCount
    ) {
        super(errorCode);
        this.status = status;
        this.errorCode = errorCode;
        this.activeBookingCount = activeBookingCount;
    }

    public static RoomFailure of(
            ApiStatus status,
            String errorCode
    ) {
        return new RoomFailure(status, errorCode, null);
    }

    public static RoomFailure invalidInput() {
        return of(ApiStatus.INVALID_INPUT, "INVALID_INPUT");
    }

    public static RoomFailure notFound() {
        return of(ApiStatus.NOT_FOUND, "NOT_FOUND");
    }

    public static RoomFailure conflict(String errorCode) {
        return of(ApiStatus.CONFLICT, errorCode);
    }

    public static RoomFailure bookingConflict(
            String errorCode,
            long count
    ) {
        return new RoomFailure(
                ApiStatus.CONFLICT,
                errorCode,
                count
        );
    }
}
