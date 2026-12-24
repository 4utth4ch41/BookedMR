package com.bookedmr.backend.user.controller;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.bookedmr.backend.common.ApiStatus;
import com.bookedmr.backend.user.service.UserQueryService.InvalidQueryException;

@RestControllerAdvice(
        assignableTypes = {
            AdminUserController.class,
            UserProfileController.class
        }
)
public class UserErrors {

    private static final Logger log =
            LoggerFactory.getLogger(UserErrors.class);

    // เงื่อนไขการค้นหาหรือ Parameter ไม่ถูกต้อง
    @ExceptionHandler({
            InvalidQueryException.class,
            MethodArgumentTypeMismatchException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class
    })
    public ResponseEntity<Map<String, String>> invalidInput() {

        return error(ApiStatus.INVALID_INPUT);
    }

    // ข้อผิดพลาดภายในระบบที่ไม่ได้คาดการณ์ไว้
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> unexpected(
            Exception exception
    ) {

        // ไม่บันทึก Request Parameter หรือข้อมูลส่วนบุคคล
        log.error(
                "User management request failed: {}",
                exception.getClass().getSimpleName()
        );

        return error(ApiStatus.INTERNAL_ERROR);
    }

    // สร้าง Error Response จาก ApiStatus ส่วนกลาง
    private ResponseEntity<Map<String, String>> error(
            ApiStatus status
    ) {

        return ResponseEntity
                .status(status.getStatus())
                .body(Map.of(
                        "error",
                        status.getErrorCode()
                ));
    }

    @ExceptionHandler(
        com.bookedmr.backend.user.service.UserProfileService.ProfileFailure.class
    )
    public ResponseEntity<Map<String, String>> profileFailure(
        com.bookedmr.backend.user.service.UserProfileService.ProfileFailure failure
    ) {
        return error(failure.status);
    }

    @ExceptionHandler(
        com.bookedmr.backend.auth.service.AuthFailure.class
    )
    public ResponseEntity<Map<String, String>> authFailure(
        com.bookedmr.backend.auth.service.AuthFailure failure
    ) {
        return error(failure.code.apiStatus);
    }

    @ExceptionHandler(
        org.springframework.dao.DataIntegrityViolationException.class
    )
    public ResponseEntity<Map<String, String>> conflict() {
        return error(ApiStatus.CONFLICT);
    }

}
