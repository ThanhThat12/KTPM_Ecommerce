package com.example.ecommerce.media.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ImageTypeTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 1, 2, 3};
    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1};
    static final byte[] WEBP = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);
    static final byte[] GIF = "GIF89a......".getBytes(StandardCharsets.US_ASCII);

    @Test
    void detectsSupportedImagesFromMagicBytes() {
        assertEquals(Optional.of(ImageType.PNG), ImageType.detect(PNG));
        assertEquals(Optional.of(ImageType.JPEG), ImageType.detect(JPEG));
        assertEquals(Optional.of(ImageType.WEBP), ImageType.detect(WEBP));
        assertEquals(Optional.of(ImageType.GIF), ImageType.detect(GIF));
    }

    @Test
    void rejectsNonImagesAndTooShortHeaders() {
        assertEquals(Optional.empty(), ImageType.detect("<html><script>".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(Optional.empty(), ImageType.detect("<svg xmlns=".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(Optional.empty(), ImageType.detect(new byte[]{(byte) 0xFF, (byte) 0xD8}));
        assertEquals(Optional.empty(), ImageType.detect("RIFF\u0000\u0000\u0000\u0000WAVE".getBytes(StandardCharsets.ISO_8859_1)));
        assertEquals(Optional.empty(), ImageType.detect(new byte[0]));
    }

    @Test
    void webpNeedsBothRiffAndWebpMarkers() {
        assertEquals(Optional.empty(), ImageType.detect("xxxxxxxxWEBP".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(Optional.empty(), ImageType.detect("<html><bWEBP<script>".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void gifNeedsFullVersionedHeader() {
        assertEquals(Optional.of(ImageType.GIF), ImageType.detect("GIF87a......".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(Optional.empty(), ImageType.detect("GIF8xxxxxxxx".getBytes(StandardCharsets.US_ASCII)));
    }
}
