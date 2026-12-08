package com.example.ecommerce.media.service;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Predicate;

/** Supported images, recognised by their first bytes ("magic bytes"), which a renamed file cannot fake. */
public enum ImageType {

    JPEG("image/jpeg", ".jpg", h -> has(h, 0, 0xFF, 0xD8, 0xFF)),
    PNG("image/png", ".png", h -> has(h, 0, 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n')),
    GIF("image/gif", ".gif", h -> has(h, 0, "GIF87a") || has(h, 0, "GIF89a")),
    WEBP("image/webp", ".webp", h -> has(h, 0, "RIFF") && has(h, 8, "WEBP")); // "RIFF" + 4-byte size + "WEBP"

    public static final int HEADER_LENGTH = 12;

    private final String mimeType;
    private final String extension;
    private final Predicate<byte[]> matcher;

    ImageType(String mimeType, String extension, Predicate<byte[]> matcher) {
        this.mimeType = mimeType;
        this.extension = extension;
        this.matcher = matcher;
    }

    public String mimeType() {
        return mimeType;
    }

    public String extension() {
        return extension;
    }

    public static Optional<ImageType> detect(byte[] header) {
        return Arrays.stream(values()).filter(type -> type.matcher.test(header)).findFirst();
    }

    private static boolean has(byte[] header, int offset, String ascii) {
        return has(header, offset, ascii.getBytes(StandardCharsets.US_ASCII));
    }

    private static boolean has(byte[] header, int offset, int... signature) {
        byte[] bytes = new byte[signature.length];
        for (int i = 0; i < signature.length; i++) {
            bytes[i] = (byte) signature[i];
        }
        return has(header, offset, bytes);
    }

    private static boolean has(byte[] header, int offset, byte[] signature) {
        int end = offset + signature.length;
        return header.length >= end && Arrays.equals(header, offset, end, signature, 0, signature.length);
    }
}
