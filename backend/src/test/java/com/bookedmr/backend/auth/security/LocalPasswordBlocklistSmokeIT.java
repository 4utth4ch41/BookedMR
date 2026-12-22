package com.bookedmr.backend.auth.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// Opt in with ./mvnw -o -Dtest=LocalPasswordBlocklistSmokeIT test
class LocalPasswordBlocklistSmokeIT {

    @Test
    void validatesAgainstEnvironmentConfiguredBlocklist() {
        String location = System.getenv("BOOKEDMR_SECURITY_PASSWORD_BLOCKLIST");
        assertTrue(location != null && !location.isBlank(),
                "BOOKEDMR_SECURITY_PASSWORD_BLOCKLIST is required");

        new ApplicationContextRunner()
                .withUserConfiguration(PasswordValidator.class, LocalUnsafePasswordChecker.class)
                .run(context -> {
                    assertTrue(location.equals(context.getEnvironment()
                            .getProperty("bookedmr.security.password.blocklist")),
                            "Spring did not bind the blocklist environment variable");

                    Path file = Path.of(location);
                    assertTrue(Files.isRegularFile(file) && Files.isReadable(file),
                            "Blocklist must be a readable local file");
                    String blocked;
                    try (var lines = Files.lines(file, StandardCharsets.UTF_8)) {
                        blocked = lines.filter(line -> {
                            int length = line.codePointCount(0, line.length());
                            return length >= 15 && length <= 128;
                        }).findFirst().orElse(null);
                    }
                    assertNotNull(blocked, "Blocklist has no entry eligible under D07");

                    var checker = context.getBean(LocalUnsafePasswordChecker.class);
                    var validator = context.getBean(PasswordValidator.class);
                    assertTrue(checker.isUnsafe(blocked), "Eligible entry was not loaded");
                    assertThrows(IllegalArgumentException.class, () -> validator.validate(blocked));

                    String candidate = UUID.randomUUID().toString();
                    assertFalse(checker.isUnsafe(candidate), "Random candidate is blocklisted");
                    validator.validate(candidate);
                });
    }
}
