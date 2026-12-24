package com.bookedmr.backend.auth.controller;

import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.bookedmr.backend.auth.service.AuthFailure;
import com.bookedmr.backend.common.ApiStatus;

@RestControllerAdvice(assignableTypes = AuthController.class)
class AuthErrors {
    @ExceptionHandler(AuthFailure.class)
    ResponseEntity<?> rejected(AuthFailure failure) {
        var response = ResponseEntity.status(failure.code.status);
        if (failure.code.status == HttpStatus.UNAUTHORIZED) response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        return response.body(Map.of("error", failure.code.apiStatus.getErrorCode()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<?> malformed() {
        return ResponseEntity.status(ApiStatus.INVALID_INPUT.getStatus())
                .body(Map.of("error", ApiStatus.INVALID_INPUT.getErrorCode()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<?> conflict() {
        return ResponseEntity.status(ApiStatus.CONFLICT.getStatus())
                .body(Map.of("error", ApiStatus.CONFLICT.getErrorCode()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected() {
        return ResponseEntity.status(ApiStatus.INTERNAL_ERROR.getStatus())
                .body(Map.of("error", ApiStatus.INTERNAL_ERROR.getErrorCode()));
    }
}
