package com.bookedmr.backend.auth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.bookedmr.backend.config.SecurityConfig;

class PasswordEncoderTests {

    private final PasswordEncoder encoder = new SecurityConfig().passwordEncoder();
    private final String candidate = " " + UUID.randomUUID() + " ห้องประชุม ";

    @Test
    void usesArgon2idWithConfiguredCostsAndFitsPasswordColumn() {
        String encoded = encoder.encode(candidate);
        assertTrue(encoded.length() <= 255);
        String[] parts = encoded.split("\\$");
        assertEquals(6, parts.length);
        assertEquals("argon2id", parts[1]);
        assertEquals("v=19", parts[2]);
        assertEquals("m=19456,t=2,p=1", parts[3]);
        assertEquals(16, Base64.getDecoder().decode(parts[4]).length);
        assertEquals(32, Base64.getDecoder().decode(parts[5]).length);
    }

    @Test
    void matchesOnlyTheExactPassword() {
        String encoded = encoder.encode(candidate);
        assertTrue(encoder.matches(candidate, encoded));
        assertFalse(encoder.matches(candidate + "x", encoded));
        assertFalse(encoder.matches(candidate.strip(), encoded));
    }

    @Test
    void generatesFreshSalts() {
        String firstSalt = encoder.encode(candidate).split("\\$")[4];
        String secondSalt = encoder.encode(candidate).split("\\$")[4];
        assertFalse(firstSalt.equals(secondSalt));
    }
}
