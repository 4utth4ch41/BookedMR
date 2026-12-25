package com.bookedmr.backend.common;

import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * Central HTTP status and response messages for BookedMR.
 */
@JsonFormat(shape = JsonFormat.Shape.OBJECT)
public enum ApiStatus {

    // ==========================================
    // 2xx - การดำเนินการสำเร็จ
    // ==========================================

    // 200 - ดำเนินการสำเร็จ
    SUCCESS(HttpStatus.OK, "Success", "ดำเนินการสำเร็จ"),

    // 201 - สร้างข้อมูลสำเร็จ
    CREATED(HttpStatus.CREATED, "Created successfully", "สร้างข้อมูลสำเร็จ"),

    // 202 - รับคำขอแล้ว
    ACCEPTED(HttpStatus.ACCEPTED, "Request accepted", "ระบบได้รับคำขอแล้ว"),

    // 204 - สำเร็จโดยไม่มี Response Body
    NO_CONTENT(HttpStatus.NO_CONTENT, "No content", "ดำเนินการสำเร็จโดยไม่มีข้อมูลส่งกลับ"),


    // ==========================================
    // 4xx - ข้อผิดพลาดจากคำขอของผู้ใช้งาน
    // ==========================================

    // 400 - ข้อมูลที่ส่งมาไม่ถูกต้อง
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "Invalid request", "คำขอไม่ถูกต้อง"),

    // 401 - ยังไม่ได้ยืนยันตัวตน
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Unauthorized", "กรุณาเข้าสู่ระบบเพื่อดำเนินการต่อ"),

    // 403 - ไม่มีสิทธิ์เข้าถึง
    FORBIDDEN(HttpStatus.FORBIDDEN, "Access denied", "คุณไม่มีสิทธิ์เข้าถึงข้อมูลหรือดำเนินการนี้"),

    // 404 - ไม่พบข้อมูล
    NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found", "ไม่พบข้อมูลที่ต้องการ"),

    // 405 - ไม่รองรับ HTTP Method
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed", "ระบบไม่รองรับวิธีการส่งคำขอนี้"),

    // 406 - ไม่รองรับรูปแบบ Response ที่ร้องขอ
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "Not acceptable", "ระบบไม่สามารถส่งข้อมูลกลับในรูปแบบที่ร้องขอได้"),

    // 408 - หมดเวลารับคำขอ
    REQUEST_TIMEOUT(HttpStatus.REQUEST_TIMEOUT, "Request timeout", "ระบบไม่ได้รับคำขอภายในเวลาที่กำหนด"),

    // 409 - ข้อมูลหรือสถานะขัดแย้งกัน
    CONFLICT(HttpStatus.CONFLICT, "Data conflict", "ข้อมูลขัดแย้งกับข้อมูลที่มีอยู่ในระบบ"),

    // 410 - ทรัพยากรไม่สามารถใช้งานได้อีก
    GONE(HttpStatus.GONE, "Resource no longer available", "ข้อมูลนี้ไม่พร้อมใช้งานอีกต่อไป"),

    // 413 - ขนาดข้อมูลเกินกำหนด
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "Payload too large", "ข้อมูลที่ส่งมามีขนาดเกินกำหนด"),

    // 415 - ไม่รองรับประเภทข้อมูล
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported media type", "ระบบไม่รองรับประเภทข้อมูลที่ส่งมา"),

    // 422 - เข้าใจคำขอแต่ไม่สามารถประมวลผลได้
    UNPROCESSABLE_CONTENT(HttpStatus.valueOf(422), "Unprocessable content", "ระบบไม่สามารถประมวลผลข้อมูลที่ส่งมาได้"),

    // 429 - ส่งคำขอบ่อยเกินกำหนด
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "Too many requests", "คุณส่งคำขอบ่อยเกินไป กรุณารอสักครู่แล้วลองใหม่"),


    // ==========================================
    // 5xx - ข้อผิดพลาดจากระบบ Server
    // ==========================================

    // 500 - เกิดข้อผิดพลาดภายในระบบ
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error", "เกิดข้อผิดพลาดภายในระบบ กรุณาลองใหม่ภายหลัง"),

    // 501 - ระบบยังไม่รองรับการทำงาน
    NOT_IMPLEMENTED(HttpStatus.NOT_IMPLEMENTED, "Not implemented", "ระบบยังไม่รองรับการทำงานนี้"),

    // 502 - ได้รับ Response ที่ไม่ถูกต้องจาก Upstream
    BAD_GATEWAY(HttpStatus.BAD_GATEWAY, "Bad gateway", "ระบบได้รับข้อมูลตอบกลับที่ไม่ถูกต้องจากบริการที่เชื่อมต่อ"),

    // 503 - บริการไม่พร้อมใช้งาน
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable", "บริการไม่พร้อมใช้งานชั่วคราว กรุณาลองใหม่ภายหลัง"),

    // 504 - Upstream ใช้เวลาตอบกลับเกินกำหนด
    GATEWAY_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "Gateway timeout", "บริการที่เชื่อมต่อไม่ตอบกลับภายในเวลาที่กำหนด"),


    // ==========================================
    // Authentication - การยืนยันตัวตน
    // ==========================================

    // 400 - ข้อมูลไม่ถูกต้อง
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "Invalid input", "ข้อมูลไม่ถูกต้อง กรุณาตรวจสอบข้อมูลที่กรอก"),

    // 400 - Token ไม่ถูกต้องหรือหมดอายุ
    INVALID_TOKEN(HttpStatus.BAD_REQUEST, "Invalid token", "โทเคนไม่ถูกต้องหรือหมดอายุแล้ว"),

    // 400 - รหัสผ่านไม่ผ่านข้อกำหนด
    PASSWORD_REJECTED(HttpStatus.BAD_REQUEST, "Password rejected", "รหัสผ่านไม่ผ่านข้อกำหนดด้านความปลอดภัย"),

    // 401 - Username หรือ Password ไม่ถูกต้อง
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid credentials", "ชื่อผู้ใช้หรือรหัสผ่านไม่ถูกต้อง"),

    // 429 - ส่งคำขอบ่อยเกินกำหนด
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests", "คุณส่งคำขอบ่อยเกินไป กรุณารอสักครู่แล้วลองใหม่"),

    // 503 - บริการไม่พร้อมใช้งาน
    UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable", "บริการไม่พร้อมใช้งานชั่วคราว กรุณาลองใหม่ภายหลัง"),

    // 500 - เกิดข้อผิดพลาดภายในระบบ
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error", "เกิดข้อผิดพลาดภายในระบบ กรุณาลองใหม่ภายหลัง");


    // ==========================================
    // Properties
    // ==========================================

    private final HttpStatus status;
    private final String message;
    private final String messageTh;


    // ==========================================
    // Constructor
    // ==========================================

    ApiStatus(HttpStatus status, String message, String messageTh) {
        this.status = status;
        this.message = message;
        this.messageTh = messageTh;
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

    public String getMessageTh() {
        return messageTh;
    }

    public String getErrorCode() {
        return name();
    }
}
