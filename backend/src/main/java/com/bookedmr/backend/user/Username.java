package com.bookedmr.backend.user;

import java.util.Locale;
import java.util.regex.Pattern;

public final class Username {
    private static final Pattern FORMAT = Pattern.compile("[a-zA-Z0-9._-]{3,30}");

    private Username() {}

    public static String normalize(String value) {
        // Reject non-ASCII input before case folding. Never trim an identifier.
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid username");
        }
        return value.toLowerCase(Locale.ROOT);
    }
}
