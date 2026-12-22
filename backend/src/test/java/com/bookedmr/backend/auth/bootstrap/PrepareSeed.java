package com.bookedmr.backend.auth.bootstrap;

import java.io.Console;
import java.io.IOError;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Optional;

import com.bookedmr.backend.auth.security.LocalUnsafePasswordChecker;
import com.bookedmr.backend.auth.security.PasswordValidator;
import com.bookedmr.backend.config.SecurityConfig;

// Offline test fixture preparation only. No application startup or database access.
public final class PrepareSeed {
    private static final Path OUTPUT = Path.of("dev-seed/V8__seed_first_admin.sql");

    public static void main(String[] args) {
        try {
            if (args.length != 0 || System.console() == null || Files.exists(OUTPUT)) {
                throw new IllegalStateException();
            }
            prepare(System.console());
            System.out.println("Development migration prepared. No database accessed.");
        } catch (Exception | IOError failure) {
            System.err.println("Seed preparation failed. Check policy, configuration and output path.");
            System.exit(1);
        }
    }

    private static void prepare(Console console) throws Exception {
        var policy = new EmailPolicy(console.readLine("Approved domains (comma separated): "));
        String email = policy.validate(console.readLine("Approved development email: "));
        String first = name(console.readLine("First name: "));
        String last = name(console.readLine("Last name: "));
        var checker = new LocalUnsafePasswordChecker(System.getenv("BOOKEDMR_SECURITY_PASSWORD_BLOCKLIST"));
        char[] password = null;
        char[] confirmation = null;
        try {
            password = console.readPassword("Development password: ");
            confirmation = console.readPassword("Confirm password: ");
            if (password == null || !Arrays.equals(password, confirmation)) {
                throw new IllegalArgumentException();
            }
            String candidate = new String(password);
            new PasswordValidator(Optional.of(checker)).validate(candidate);
            var encoder = new SecurityConfig().passwordEncoder();
            String hash = encoder.encode(candidate);
            if (!encoder.matches(candidate, hash)) {
                throw new IllegalStateException();
            }
            String sql = Files.readString(Path.of("dev-seed/first-admin.sql.template"))
                    .formatted(literal(email), literal(first), literal(last), literal(hash));
            Files.createFile(OUTPUT, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.writeString(OUTPUT, sql);
        } finally {
            if (password != null) Arrays.fill(password, (char) 0);
            if (confirmation != null) Arrays.fill(confirmation, (char) 0);
        }
    }

    private static String literal(String value) {
        if (value.contains("$seed$") || value.contains("${") || value.contains("\\")
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException();
        }
        return "'" + value.replace("'", "''") + "'";
    }

    static String name(String value) {
        if (value == null) {
            throw new IllegalArgumentException();
        }
        String name = value.strip();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 100) {
            throw new IllegalArgumentException();
        }
        return name;
    }
}
