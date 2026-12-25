package com.bookedmr.backend.user.service;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.bookedmr.backend.user.service.UserProfileService.ProfileFailure;

class AvatarStorageTests {
    @TempDir Path dir;
    private AvatarStorage store() { return new AvatarStorage(dir.resolve("avatars").toString()); }

    private byte[] image(String format, int width) throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, 4, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    @Test void reencodesSupportedFormats() throws Exception {
        for (String format : List.of("jpeg", "png", "webp")) {
            byte[] bytes = format.equals("webp") ? Base64.getDecoder().decode(
                    "UklGRiQAAABXRUJQVlA4IBgAAAAwAQCdASoEAAQAAUAmJaQAA3AA/v02aAA=") : image(format, 500);
            byte[] png = store().normalize(new ByteArrayInputStream(bytes), "image/" + format);
            assertEquals(0x89, Byte.toUnsignedInt(png[0]));
            assertTrue(ImageIO.read(new ByteArrayInputStream(png)).getWidth() <= 256);
        }
    }

    @Test void rejectsMalformedSpoofedOversizedAndUnsafeImages() throws Exception {
        var png = image("png", 5);
        var corrupt = png.clone();
        corrupt[32] ^= 1;
        for (byte[] bad : List.of(corrupt, "<svg/>".getBytes(), new byte[0], image("jpeg", 4),
                image("png", 4097), Arrays.copyOf(png, png.length-1), new byte[5*1024*1024+1])) {
            assertThrows(ProfileFailure.class, () -> store().normalize(new ByteArrayInputStream(bad), "image/png"));
        }
        assertThrows(ProfileFailure.class, () -> store().normalize(new ByteArrayInputStream(png), "image/svg+xml"));
    }

    private UUID replace(UUID old, byte[] bytes, boolean commit) {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            return store().replace(old, bytes);
        } finally {
            for (var sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(commit ? TransactionSynchronization.STATUS_COMMITTED :
                        TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            TransactionSynchronizationManager.clear();
        }
    }

    @Test void replacementAndDeleteRespectCommitAndRollback() {
        UUID first = replace(null, new byte[]{1}, true);
        UUID failed = replace(first, new byte[]{2}, false);
        assertThrows(ProfileFailure.class, () -> store().read(failed));
        assertArrayEquals(new byte[]{1}, store().read(first));
        UUID second = replace(first, new byte[]{3}, true);
        assertThrows(ProfileFailure.class, () -> store().read(first));
        replace(second, null, false);
        assertArrayEquals(new byte[]{3}, store().read(second));
        replace(second, null, true);
        assertThrows(ProfileFailure.class, () -> store().read(second));
    }

    @Test void storageFailureAndSymlinkFailClosed() throws Exception {
        Files.createSymbolicLink(dir.resolve("avatars"), dir);
        assertThrows(ProfileFailure.class, () -> replace(null, new byte[]{1}, false));
        try (var files = Files.list(dir)) { assertEquals(1, files.count()); }
    }
}
