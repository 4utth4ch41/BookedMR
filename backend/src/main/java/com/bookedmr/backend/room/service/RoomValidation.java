package com.bookedmr.backend.room.service;

import java.util.Locale;
import java.util.regex.Pattern;

import com.bookedmr.backend.common.AdminActionReason;

public final class RoomValidation {

    private static final Pattern CODE_PATTERN =
            Pattern.compile("^[A-Za-z0-9_-]{1,50}$");

    private RoomValidation() {}

    public static Long id(Long value) {
        if (value == null || value <= 0) {
            throw RoomFailure.invalidInput();
        }
        return value;
    }

    public static String code(String value) {
        if (value == null) {
            throw RoomFailure.invalidInput();
        }

        String normalized = value.strip();

        if (!CODE_PATTERN.matcher(normalized).matches()) {
            throw RoomFailure.invalidInput();
        }

        return normalized.toUpperCase(Locale.ROOT);
    }

    public static String name(String value) {
        if (value == null) {
            throw RoomFailure.invalidInput();
        }

        String normalized = value.strip();

        if (normalized.isBlank()
                || normalized.codePointCount(
                        0, normalized.length()) > 150
                || normalized.codePoints()
                        .anyMatch(Character::isISOControl)) {
            throw RoomFailure.invalidInput();
        }

        return normalized;
    }

    public static Integer capacity(Integer value) {
        if (value == null || value < 1) {
            throw RoomFailure.invalidInput();
        }
        return value;
    }

    public static String description(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        if (value.indexOf('\0') >= 0) {
            throw RoomFailure.invalidInput();
        }

        return value.strip();
    }

    public static Integer displayOrder(Integer value) {
        if (value == null) {
            return 0;
        }

        if (value < 0) {
            throw RoomFailure.invalidInput();
        }

        return value;
    }

    public static String confirmedReason(
            Boolean confirmed,
            String reason
    ) {
        if (!Boolean.TRUE.equals(confirmed)) {
            throw RoomFailure.invalidInput();
        }

        try {
            return AdminActionReason.validate(reason);
        } catch (IllegalArgumentException ex) {
            throw RoomFailure.invalidInput();
        }
    }

    public static String searchPattern(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String escaped = value.strip()
                .toLowerCase(Locale.ROOT)
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");

        return "%" + escaped + "%";
    }
}
