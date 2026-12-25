package com.bookedmr.backend.room.service;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.bookedmr.backend.common.ApiStatus;
import java.awt.Color;
import javax.imageio.ImageWriteParam;

@Component
public class RoomImageStorage {
    private static final int LIMIT = 5 * 1024 * 1024;
    private final Path root;
    private final java.util.Set<UUID> pendingCleanup = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public RoomImageStorage(@Value("${bookedmr.room.image.directory:${user.home}/.bookedmr/room-images}") String directory) {
        root = Path.of(directory).normalize();
    }

    public byte[] normalize(InputStream input, String mime) {
        String format = switch (mime == null ? "" : mime) {
            case "image/jpeg" -> "JPEG";
            case "image/png" -> "PNG";
            case "image/webp" -> "WebP";
            default -> throw failure(ApiStatus.UNSUPPORTED_MEDIA_TYPE);
        };
        try {
            byte[] bytes = input.readNBytes(LIMIT + 1);
            if (bytes.length > LIMIT) throw failure(ApiStatus.PAYLOAD_TOO_LARGE);
            try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var reader = ImageIO.getImageReadersByFormatName(format).next();
                try {
                    if (!reader.getOriginatingProvider().canDecodeInput(stream)) throw new IOException();
                    stream.seek(0);
                    reader.setInput(stream, true, true);
                    reader.addIIOReadWarningListener((source, warning) -> {
                        throw failure(ApiStatus.INVALID_INPUT);
                    });
                    int w = reader.getWidth(0), h = reader.getHeight(0);
                    if (w < 1 || h < 1 || w > 4096 || h > 4096) throw new IOException();
                    if (format.equals("JPEG") && (bytes[bytes.length-2] != -1 || bytes[bytes.length-1] != -39))
                        throw new IOException();
                    if (format.equals("PNG")) validatePngChunks(bytes);
                    if (format.equals("WebP") && java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                            .getInt(4) != bytes.length - 8) throw new IOException();
                    BufferedImage image = reader.read(0);
                    double scale = Math.min(1, 1600.0 / Math.max(w, h));
                    var result = new BufferedImage(Math.max(1,(int)(w*scale)), Math.max(1,(int)(h*scale)),
                            BufferedImage.TYPE_INT_RGB);
                    var graphics = result.createGraphics();
                    try {
                        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        graphics.setColor(Color.WHITE);
                        graphics.fillRect(0, 0, result.getWidth(), result.getHeight());
                        graphics.drawImage(image, 0, 0, result.getWidth(), result.getHeight(), null);
                    } finally {
                        graphics.dispose();
                    }
                    var output = new ByteArrayOutputStream();
                    try (var out = new MemoryCacheImageOutputStream(output)) {
                        
                        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
                        try {
                            writer.setOutput(out);
                            var params = writer.getDefaultWriteParam();
                            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                            params.setCompressionQuality(0.85f);
                            writer.write(null, new javax.imageio.IIOImage(
                                    result, null, null), params);
                        } finally {
                            writer.dispose();
                        }

                    }
                    byte[] normalized = output.toByteArray();
                    if (normalized.length > LIMIT)
                        throw failure(ApiStatus.PAYLOAD_TOO_LARGE);
                    return normalized;
                } finally {
                    reader.dispose();
                }
            }
        } catch (RoomFailure failure) {
            throw failure;
        } catch (IOException | RuntimeException failure) {
            throw failure(ApiStatus.INVALID_INPUT);
        }
    }

    // ImageIO may skip CRC checks and ignore data following IEND.
    private void validatePngChunks(byte[] bytes) throws IOException {
        var chunks = java.nio.ByteBuffer.wrap(bytes).position(8);
        var crc = new java.util.zip.CRC32();
        while (chunks.remaining() >= 12) {
            int size = chunks.getInt();
            if (size < 0 || size > chunks.remaining() - 8) throw new IOException();
            crc.reset();
            crc.update(bytes, chunks.position(), size + 4);
            int type = chunks.getInt();
            chunks.position(chunks.position() + size);
            if (chunks.getInt() != (int) crc.getValue()) throw new IOException();
            if (type == 0x49454e44) {
                if (size != 0 || chunks.hasRemaining()) throw new IOException();
                return;
            }
        }
        throw new IOException();
    }

    private Path file(UUID ref) throws IOException {
        if (!root.isAbsolute()) throw new IOException();
        for (Path parent = root; parent != null; parent = parent.getParent()) {
            Path git = parent.resolve(".git");
            if (Files.isSymbolicLink(parent) || Files.isRegularFile(git) ||
                    Files.exists(git.resolve("HEAD")) || (Files.exists(parent.resolve("backend/pom.xml")) &&
                    Files.exists(parent.resolve("frontend/angular.json")))) {
                throw new IOException();
            }
        }
        Files.createDirectories(root, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        if (!root.toRealPath().equals(root) ||
                !Files.getPosixFilePermissions(root).equals(PosixFilePermissions.fromString("rwx------"))) {
            throw new IOException();
        }
        return root.resolve(ref + ".jpg");
    }

    public byte[] read(UUID ref) {
        if (ref == null) return null;
        try (var input = Files.newInputStream(file(ref), LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(LIMIT + 1);
            if (bytes.length > LIMIT) throw new IOException();
            return bytes;
        } catch (IOException ex) {
            throw failure(ApiStatus.UNAVAILABLE);
        }
    }

    // The caller holds the meeting room row lock until commit. A fresh UUID never overwrites an old image.
    public UUID replace(UUID old, byte[] image) {
        if (!TransactionSynchronizationManager.isActualTransactionActive() ||
                !TransactionSynchronizationManager.isSynchronizationActive()) throw new IllegalStateException();
        pendingCleanup.forEach(this::remove);
        UUID next = image == null ? null : UUID.randomUUID();
        if (next != null) {
            try {
                Files.createFile(file(next), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            } catch (IOException ex) {
                throw failure(ApiStatus.UNAVAILABLE);
            }
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) remove(old);
                if (status == STATUS_ROLLED_BACK) remove(next);
            }
        });
        if (next != null) {
            try (var output = Files.newOutputStream(file(next), StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                output.write(image);
            } catch (IOException ex) {
                throw failure(ApiStatus.UNAVAILABLE);
            }
        }
        return next;
    }

    private void remove(UUID ref) {
        if (ref == null) return;
        try {
            Files.deleteIfExists(file(ref));
            pendingCleanup.remove(ref);
        } catch (IOException ex) {
            pendingCleanup.add(ref);
            org.slf4j.LoggerFactory.getLogger(RoomImageStorage.class).warn("Room image cleanup pending");
        }
    }

    private static RoomFailure failure(ApiStatus status) {
        return RoomFailure.of(status, status.getErrorCode());
    }
}
