package com.bookedmr.backend.auth.security;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LocalUnsafePasswordChecker implements UnsafePasswordChecker {

    private final Set<String> entries;

    public LocalUnsafePasswordChecker(@Value("${bookedmr.security.password.blocklist:}") String location) {
        this.entries = load(location);
    }

    private static Set<String> load(String location) {
        if (location == null || location.isBlank()) {
            return Set.of();
        }

        try {
            Path path = Path.of(location);
            if (!Files.isRegularFile(path)) {
                return Set.of();
            }

            Set<String> passwords = new HashSet<>();
            try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.isEmpty()) {
                        passwords.add(line);
                    }
                }
            }
            return Set.copyOf(passwords);
        } catch (IOException | InvalidPathException | SecurityException ex) {
            // Discard partial reads. An empty snapshot disables password approval.
            return Set.of();
        }
    }

    @Override
    public boolean isUnsafe(String password) {
        if (entries.isEmpty()) {
            throw new IllegalStateException("Local password blocklist is unavailable");
        }
        return entries.contains(password);
    }
}
