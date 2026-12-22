package com.bookedmr.backend.auth.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class SecureTokenGeneratorTests {

    private final SecureTokenGenerator tokens = new SecureTokenGenerator();

    @Test
    void generatesDistinctUnpaddedUrlSafeTokensAndLowercaseHashes() {
        String first = tokens.generate();
        String second = tokens.generate();
        assertFalse(first.equals(second));
        assertTrue(first.matches("[A-Za-z0-9_-]{43}"));
        assertTrue(Base64.getUrlDecoder().decode(first).length == 32);
        assertTrue(tokens.hash(first).matches("[0-9a-f]{64}"));
        assertFalse(tokens.hash(first).equals(tokens.hash(second)));
    }

    @Test
    void hashesTheRawBase64TextAgainstKnownSha256Vectors() {
        // Independent SHA-256 vectors for the encodings of 32 zero bytes and bytes 0..31.
        assertTrue(tokens.hash("A".repeat(43))
                .equals("0f007385b6f9d4b7eeb2748605afe1a984a0a3bfa3f014d09e2a784ce9e5cd1a"));
        assertTrue(tokens.hash("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8")
                .equals("ea866a757e4c38babfa8127cbe9a409d3e1f93a00ff1488ff735fcf917afffd0"));
    }

    @Test
    void rejectsMalformedAndNonCanonicalInputs() {
        String prefix = "A".repeat(42);
        for (String invalid : new String[] {
                null, "", prefix, prefix + "AA", prefix + "A=", prefix + "=",
                prefix + " ", prefix + "+", prefix + "/", prefix + "界", prefix + "B"
        }) {
            var error = assertThrows(IllegalArgumentException.class, () -> tokens.hash(invalid));
            assertTrue("Invalid token format".equals(error.getMessage()));
        }
    }
}
