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

@RestControllerAdvice(assignableTypes = AuthController.class)
class AuthErrors {
    @ExceptionHandler(AuthFailure.class)
    ResponseEntity<?> rejected(AuthFailure failure) {
        var response = ResponseEntity.status(failure.code.status);
        if (failure.code.status == HttpStatus.UNAUTHORIZED) response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        return response.body(Map.of("error", failure.code.name()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<?> malformed() {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_INPUT"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<?> conflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "CONFLICT"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected() {
        return ResponseEntity.internalServerError().body(Map.of("error", "INTERNAL_ERROR"));
    }
}
