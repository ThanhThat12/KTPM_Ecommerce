package com.example.ecommerce.media.service;

import java.util.Arrays;
import java.util.Optional;

/** Supported images, recognised by their first bytes ("magic bytes"), which a renamed file cannot fake. */
public enum ImageType {

    JPEG("image/jpeg", ".jpg", 0, 0xFF, 0xD8, 0xFF),
    PNG("image/png", ".png", 0, 0x89, 'P', 'N', 'G'),
    GIF("image/gif", ".gif", 0, 'G', 'I', 'F', '8'),
    WEBP("image/webp", ".webp", 8, 'W', 'E', 'B', 'P');   // "RIFF" + 4-byte size + "WEBP"

    public static final int HEADER_LENGTH = 12;

    private final String mimeType;
    private final String extension;
    private final int offset;
    private final byte[] signature;

    ImageType(String mimeType, String extension, int offset, int... signature) {
        this.mimeType = mimeType;
        this.extension = extension;
        this.offset = offset;
        this.signature = new byte[signature.length];
        for (int i = 0; i < signature.length; i++) {
            this.signature[i] = (byte) signature[i];
        }
    }

    public String mimeType() {
        return mimeType;
    }

    public String extension() {
        return extension;
    }

    public static Optional<ImageType> detect(byte[] header) {
        return Arrays.stream(values()).filter(type -> type.matches(header)).findFirst();
    }

    private boolean matches(byte[] header) {
        int end = offset + signature.length;
        return header.length >= end && Arrays.equals(header, offset, end, signature, 0, signature.length);
    }
}
