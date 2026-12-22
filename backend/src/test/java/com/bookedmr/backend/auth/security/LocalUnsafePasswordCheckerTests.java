package com.bookedmr.backend.auth.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class LocalUnsafePasswordCheckerTests {

    private static final String ENTRY = "界🌙".repeat(8);

    @TempDir
    Path directory;

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(PasswordValidator.class, LocalUnsafePasswordChecker.class);

    @Test
    void springWiresCheckerAndValidatesCompleteUtf8Passwords() throws IOException {
        Path file = Files.writeString(directory.resolve("list.txt"), ENTRY + "\n synthetic entry \n");
        context.withPropertyValues("bookedmr.security.password.blocklist=" + file).run(beans -> {
            assertInstanceOf(LocalUnsafePasswordChecker.class, beans.getBean(UnsafePasswordChecker.class));
            PasswordValidator validator = beans.getBean(PasswordValidator.class);
            assertThrows(IllegalArgumentException.class, () -> validator.validate(ENTRY));
            assertThrows(IllegalArgumentException.class, () -> validator.validate(" synthetic entry "));
            validator.validate("synthetic entry");
            validator.validate(" " + ENTRY);
            validator.validate(ENTRY + " ");
            validator.validate(ENTRY + "x");
        });
    }

    @Test
    void unconfiguredSpringBeanRejectsValidation() {
        context.withPropertyValues("bookedmr.security.password.blocklist=").run(beans -> {
            PasswordValidator validator = beans.getBean(PasswordValidator.class);
            assertThrows(IllegalStateException.class, () -> validator.validate(ENTRY));
        });
    }

    @Test
    void keepsTheOriginalSnapshotUntilRestart() throws IOException {
        Path file = Files.writeString(directory.resolve("list.txt"), ENTRY);
        var checker = new LocalUnsafePasswordChecker(file.toString());
        Files.writeString(file, ENTRY + "x");
        assertTrue(checker.isUnsafe(ENTRY));
        assertFalse(checker.isUnsafe(ENTRY + "x"));
    }

    @Test
    void missingFileFailsClosed() {
        assertUnavailable(directory.resolve("missing.txt"));
    }

    @Test
    void directoryCannotBeUsedAsAReadableBlocklist() {
        assertUnavailable(directory);
    }

    @Test
    void unreadableUtf8DiscardsPartialResults() throws IOException {
        Path file = Files.writeString(directory.resolve("list.txt"), (ENTRY + "\n").repeat(500));
        Files.write(file, new byte[]{(byte) 0xff}, java.nio.file.StandardOpenOption.APPEND);
        assertUnavailable(file);
    }

    @Test
    void emptyFileOrOnlyEmptyLinesFailsClosed() throws IOException {
        Path file = Files.createFile(directory.resolve("list.txt"));
        assertUnavailable(file);
        assertUnavailable(Files.writeString(file, "\n\r\n"));
    }

    private static void assertUnavailable(Path file) {
        var checker = new LocalUnsafePasswordChecker(file.toString());
        var validator = new PasswordValidator(Optional.of(checker));
        assertThrows(IllegalStateException.class, () -> validator.validate(ENTRY + "x"));
    }
}
