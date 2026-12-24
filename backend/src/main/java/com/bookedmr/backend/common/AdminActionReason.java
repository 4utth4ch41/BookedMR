package com.bookedmr.backend.common;

public final class AdminActionReason {

    private AdminActionReason() {}

    // ตรวจสอบเหตุผลสำหรับการดำเนินการที่มีความเสี่ยง
    public static String validate(String value) {

        if (value == null) {
            throw new IllegalArgumentException("Reason is required");
        }

        String reason = value.strip();
        int length = reason.codePointCount(0, reason.length());

        if (reason.isBlank()
                || length < 5
                || length > 500
                || reason.codePoints()
                    .anyMatch(Character::isISOControl)) {

            throw new IllegalArgumentException("Invalid reason");
        }

        return reason;
    }
}
