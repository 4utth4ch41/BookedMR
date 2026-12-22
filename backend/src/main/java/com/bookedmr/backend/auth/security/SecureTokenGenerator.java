package com.bookedmr.backend.auth.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.stereotype.Component;

@Component
public class SecureTokenGenerator {

    private static final int TOKEN_BYTES = 32;
    private static final int TOKEN_LENGTH = 43;
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final SecureRandom random = new SecureRandom();

    /** Deliver the raw token only to the recipient. Persist only the result of hash(). */
    public String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return ENCODER.encodeToString(bytes);
    }

    public String hash(String rawToken) {
        if (rawToken == null || rawToken.length() != TOKEN_LENGTH || !isCanonical(rawToken)) {
            throw new IllegalArgumentException("Invalid token format");
        }

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(rawToken.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private static boolean isCanonical(String token) {
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(token);
            // Re-encoding also rejects non-zero unused bits in the final character.
            return decoded.length == TOKEN_BYTES && ENCODER.encodeToString(decoded).equals(token);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
