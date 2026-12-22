package com.bookedmr.backend.auth.security;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Optional;

import org.junit.jupiter.api.Test;

class PasswordValidatorTests {

    private final PasswordValidator validator = new PasswordValidator(Optional.of(candidate -> false));

    @Test
    void rejectsNullAndShortPasswords() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate(null));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(""));
        assertThrows(IllegalArgumentException.class, () -> validator.validate("a".repeat(14)));
    }

    @Test
    void acceptsFifteenCharactersWithoutCompositionRules() {
        validator.validate("a".repeat(15));
        validator.validate(" " + "ก".repeat(13) + " ");
    }

    @Test
    void countsSupplementaryCharactersOnce() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate("🌙".repeat(14)));
        validator.validate("🌙".repeat(15));
    }

    @Test
    void rejectsUnsafeCandidateWithoutTrimmingOrTruncating() {
        String blocked = " " + "界".repeat(1024) + " ";
        PasswordValidator controlled = new PasswordValidator(Optional.of(blocked::equals));
        var error = assertThrows(IllegalArgumentException.class, () -> controlled.validate(blocked));
        assertFalse(error.getMessage().contains(blocked));
        controlled.validate(blocked + "x");
    }

    @Test
    void missingCheckerCannotApprovePasswords() {
        PasswordValidator unavailable = new PasswordValidator(Optional.empty());
        assertThrows(IllegalStateException.class, () -> unavailable.validate("x".repeat(15)));
    }
}
