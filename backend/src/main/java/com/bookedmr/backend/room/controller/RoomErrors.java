package com.bookedmr.backend.room.controller;

import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.bookedmr.backend.auth.service.AuthFailure;
import com.bookedmr.backend.common.ApiStatus;
import com.bookedmr.backend.room.dto.RoomDtos.RoomErrorResponse;
import com.bookedmr.backend.room.service.RoomFailure;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice(assignableTypes = {
        AdminRoomController.class,
        AdminEquipmentController.class,
        AdminRoomEquipmentController.class,
        AdminRoomImageController.class,
        RoomImageController.class,
        AdminOperatingHoursController.class,
        AdminRoomOperatingHoursController.class,
        AdminRoomMaintenanceController.class
})
public class RoomErrors {

    // Business Rule Error
    @ExceptionHandler(RoomFailure.class)
    public ResponseEntity<RoomErrorResponse> rejected(
            RoomFailure failure
    ) {
        return ResponseEntity
                .status(failure.status.getStatus())
                .cacheControl(CacheControl.noStore())
                .body(new RoomErrorResponse(
                        failure.errorCode,
                        failure.activeBookingCount
                ));
    }

    // Authentication / Authorization Error
    @ExceptionHandler(AuthFailure.class)
    public ResponseEntity<?> authRejected(
            AuthFailure failure
    ) {
        var response = ResponseEntity
                .status(failure.code.status)
                .cacheControl(CacheControl.noStore());

        if (failure.code.status == HttpStatus.UNAUTHORIZED) {
            response.header(
                    HttpHeaders.WWW_AUTHENTICATE,
                    "Bearer"
            );
        }

        return response.body(Map.of(
                "error",
                failure.code.apiStatus.getErrorCode()
        ));
    }

    // Invalid JSON / Request Parameter
    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<RoomErrorResponse> malformed() {
        return ResponseEntity
                .status(ApiStatus.INVALID_INPUT.getStatus())
                .cacheControl(CacheControl.noStore())
                .body(new RoomErrorResponse(
                        "INVALID_INPUT",
                        null
                ));
    }

    // Unexpected Server Error
    @ExceptionHandler(Exception.class)
    public ResponseEntity<RoomErrorResponse> unexpected(
            Exception failure
    ) {
        // ไม่ส่งรายละเอียด Exception หรือข้อมูล SQL ให้ Client
        log.error(
                "Unexpected room management failure: {}",
                failure.getClass().getSimpleName()
        );

        return ResponseEntity
                .status(ApiStatus.INTERNAL_ERROR.getStatus())
                .cacheControl(CacheControl.noStore())
                .body(new RoomErrorResponse(
                        "INTERNAL_ERROR",
                        null
                ));
    }
}
