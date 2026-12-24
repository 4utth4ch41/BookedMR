package com.bookedmr.backend.common;

import org.springframework.http.HttpStatus;

/**
 * Central HTTP status and response messages for BookedMR.
 */
public enum ApiStatus {

    // ==========================================
    // 2xx - การดำเนินการสำเร็จ
    // ==========================================

    // 200 - ดำเนินการสำเร็จ
    SUCCESS(HttpStatus.OK, "Success"),

    // 201 - สร้างข้อมูลสำเร็จ
    CREATED(HttpStatus.CREATED, "Created successfully"),

    // 202 - รับคำขอแล้ว
    ACCEPTED(HttpStatus.ACCEPTED, "Request accepted"),

    // 204 - สำเร็จโดยไม่มี Response Body
    NO_CONTENT(HttpStatus.NO_CONTENT, "No content"),


    // ==========================================
    // 4xx - ข้อผิดพลาดจากคำขอของผู้ใช้งาน
    // ==========================================

    // 400 - ข้อมูลที่ส่งมาไม่ถูกต้อง
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "Invalid request"),

    // 401 - ยังไม่ได้ยืนยันตัวตน
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Unauthorized"),

    // 403 - ไม่มีสิทธิ์เข้าถึง
    FORBIDDEN(HttpStatus.FORBIDDEN, "Access denied"),

    // 404 - ไม่พบข้อมูล
    NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found"),

    // 405 - ไม่รองรับ HTTP Method
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed"),

    // 406 - ไม่รองรับรูปแบบ Response ที่ร้องขอ
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "Not acceptable"),

    // 408 - หมดเวลารับคำขอ
    REQUEST_TIMEOUT(HttpStatus.REQUEST_TIMEOUT, "Request timeout"),

    // 409 - ข้อมูลหรือสถานะขัดแย้งกัน
    CONFLICT(HttpStatus.CONFLICT, "Data conflict"),

    // 410 - ทรัพยากรไม่สามารถใช้งานได้อีก
    GONE(HttpStatus.GONE, "Resource no longer available"),

    // 413 - ขนาดข้อมูลเกินกำหนด
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "Payload too large"),

    // 415 - ไม่รองรับประเภทข้อมูล
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported media type"),

    // 422 - เข้าใจคำขอแต่ไม่สามารถประมวลผลได้
    UNPROCESSABLE_CONTENT(HttpStatus.valueOf(422), "Unprocessable content"),

    // 429 - ส่งคำขอบ่อยเกินกำหนด
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "Too many requests"),


    // ==========================================
    // 5xx - ข้อผิดพลาดจากระบบ Server
    // ==========================================

    // 500 - เกิดข้อผิดพลาดภายในระบบ
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error"),

    // 501 - ระบบยังไม่รองรับการทำงาน
    NOT_IMPLEMENTED(HttpStatus.NOT_IMPLEMENTED, "Not implemented"),

    // 502 - ได้รับ Response ที่ไม่ถูกต้องจาก Upstream
    BAD_GATEWAY(HttpStatus.BAD_GATEWAY, "Bad gateway"),

    // 503 - บริการไม่พร้อมใช้งาน
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable"),

    // 504 - Upstream ใช้เวลาตอบกลับเกินกำหนด
    GATEWAY_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "Gateway timeout"),


    // ==========================================
    // Authentication - การยืนยันตัวตน
    // ==========================================

    // 400 - ข้อมูลไม่ถูกต้อง
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "Invalid input"),

    // 400 - Token ไม่ถูกต้องหรือหมดอายุ
    INVALID_TOKEN(HttpStatus.BAD_REQUEST, "Invalid token"),

    // 400 - รหัสผ่านไม่ผ่านข้อกำหนด
    PASSWORD_REJECTED(HttpStatus.BAD_REQUEST, "Password rejected"),

    // 401 - Username หรือ Password ไม่ถูกต้อง
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid credentials"),

    // 429 - ส่งคำขอบ่อยเกินกำหนด
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests"),

    // 503 - บริการไม่พร้อมใช้งาน
    UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable"),

    // 500 - เกิดข้อผิดพลาดภายในระบบ
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error");


    // ==========================================
    // Properties
    // ==========================================

    private final HttpStatus status;
    private final String message;


    // ==========================================
    // Constructor
    // ==========================================

    ApiStatus(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }


    // ==========================================
    // Getter Methods
    // ==========================================

    public HttpStatus getStatus() {
        return status;
    }

    public int getCode() {
        return status.value();
    }

    public String getMessage() {
        return message;
    }

    public String getErrorCode() {
        return name();
    }
}
