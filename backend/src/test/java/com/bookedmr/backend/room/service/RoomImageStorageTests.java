package com.bookedmr.backend.room.service;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class RoomImageStorageTests {

    @TempDir
    Path directory;

    private RoomImageStorage storage() {
        return new RoomImageStorage(
                directory.resolve("room-images").toString()
        );
    }

    private byte[] image(
            String format, int width, int height
    ) throws Exception {

        var image = new BufferedImage(
                width, height,
                BufferedImage.TYPE_INT_RGB
        );

        var graphics = image.createGraphics();

        try {
            graphics.setColor(Color.BLUE);
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }

        var output = new ByteArrayOutputStream();

        assertTrue(ImageIO.write(image, format, output));

        return output.toByteArray();
    }

    @Test
    void convertsPngToJpeg() throws Exception {

        byte[] result = storage().normalize(
                new ByteArrayInputStream(
                        image("png", 800, 600)),
                "image/png"
        );

        assertEquals(255, result[0] & 255);
        assertEquals(216, result[1] & 255);

        var decoded = ImageIO.read(
                new ByteArrayInputStream(result));

        assertNotNull(decoded);
        assertEquals(800, decoded.getWidth());
        assertEquals(600, decoded.getHeight());
    }

    @Test
    void acceptsJpeg() throws Exception {

        byte[] result = storage().normalize(
                new ByteArrayInputStream(
                        image("jpeg", 640, 480)),
                "image/jpeg"
        );

        assertNotNull(ImageIO.read(
                new ByteArrayInputStream(result)));
    }

    @Test
    void resizesWithoutChangingAspectRatio()
            throws Exception {

        byte[] result = storage().normalize(
                new ByteArrayInputStream(
                        image("png", 3200, 1800)),
                "image/png"
        );

        var decoded = ImageIO.read(
                new ByteArrayInputStream(result));

        assertEquals(1600, decoded.getWidth());
        assertEquals(900, decoded.getHeight());
    }

    @Test
    void convertsTransparencyToWhite()
            throws Exception {

        var transparent = new BufferedImage(
                100, 100,
                BufferedImage.TYPE_INT_ARGB
        );

        var output = new ByteArrayOutputStream();

        assertTrue(ImageIO.write(
                transparent, "png", output));

        byte[] result = storage().normalize(
                new ByteArrayInputStream(
                        output.toByteArray()),
                "image/png"
        );

        var decoded = ImageIO.read(
                new ByteArrayInputStream(result));

        var color = new Color(decoded.getRGB(50, 50));

        assertTrue(color.getRed() >= 250);
        assertTrue(color.getGreen() >= 250);
        assertTrue(color.getBlue() >= 250);
    }

    @Test
    void rejectsUnsupportedMediaType() {

        var failure = assertThrows(
                RoomFailure.class,
                () -> storage().normalize(
                        new ByteArrayInputStream(
                                new byte[]{1, 2, 3}),
                        "image/svg+xml"
                )
        );

        assertEquals(
                "UNSUPPORTED_MEDIA_TYPE",
                failure.errorCode
        );
    }

    @Test
    void rejectsOversizedInput() {

        byte[] oversized =
                new byte[5 * 1024 * 1024 + 1];

        var failure = assertThrows(
                RoomFailure.class,
                () -> storage().normalize(
                        new ByteArrayInputStream(oversized),
                        "image/png"
                )
        );

        assertEquals(
                "PAYLOAD_TOO_LARGE",
                failure.errorCode
        );
    }

    @Test
    void rejectsMalformedImage() {

        var failure = assertThrows(
                RoomFailure.class,
                () -> storage().normalize(
                        new ByteArrayInputStream(
                                new byte[]{1, 2, 3}),
                        "image/png"
                )
        );

        assertEquals("INVALID_INPUT", failure.errorCode);
    }

    @Test
    void rejectsMimeMismatch() throws Exception {

        byte[] png = image("png", 100, 100);

        assertThrows(
                RoomFailure.class,
                () -> storage().normalize(
                        new ByteArrayInputStream(png),
                        "image/jpeg"
                )
        );
    }

    @Test
    void rejectsExcessiveDimensions() throws Exception {

        byte[] png = image("png", 4097, 10);

        var failure = assertThrows(
                RoomFailure.class,
                () -> storage().normalize(
                        new ByteArrayInputStream(png),
                        "image/png"
                )
        );

        assertEquals("INVALID_INPUT", failure.errorCode);
    }

    @Test
    void rejectsEmptyImage() {

        assertThrows(
                RoomFailure.class,
                () -> storage().normalize(
                        new ByteArrayInputStream(new byte[0]),
                        "image/jpeg"
                )
        );
    }

    @Test
    void acceptsWebp() throws Exception {

        byte[] webp = java.util.Base64.getDecoder().decode(
                "UklGRiQAAABXRUJQVlA4IBgAAAAwAQCdASoEAAQAAUAmJaQAA3AA/v02aAA="
        );

        byte[] result = storage().normalize(
                new ByteArrayInputStream(webp),
                "image/webp"
        );

        assertEquals(255, result[0] & 255);
        assertEquals(216, result[1] & 255);

        assertNotNull(ImageIO.read(
                new ByteArrayInputStream(result)));
    }

    @Test
    void rejectsTruncatedPng() throws Exception {

        byte[] png = image("png", 100, 100);

        byte[] truncated = java.util.Arrays.copyOf(
                png, png.length - 1);

        assertThrows(
                RoomFailure.class,
                () -> storage().normalize(
                        new ByteArrayInputStream(truncated),
                        "image/png")
        );
    }

    @Test
    void rejectsSymbolicLinkStorage() throws Exception {

        java.nio.file.Files.createSymbolicLink(
                directory.resolve("room-images"),
                directory
        );

        var failure = assertThrows(
                RoomFailure.class,
                () -> storage().read(
                        java.util.UUID.randomUUID())
        );

        assertEquals("UNAVAILABLE", failure.errorCode);
    }
}
