package com.example.ecommerce.media.service.storage;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LocalFileStorageAdapterTest {

    @TempDir
    Path root;

    private LocalFileStorageAdapter storage;

    @BeforeEach
    void setUp() {
        storage = new LocalFileStorageAdapter(root.resolve("uploads").toString());
    }

    @Test
    void storeLoadDeleteRoundTrip() {
        byte[] bytes = {1, 2, 3};

        String url = storage.store(new MockMultipartFile("file", bytes), "abc.png");

        assertEquals("/api/media/files/abc.png", url);
        assertArrayEquals(bytes, storage.load("abc.png"));
        storage.delete("abc.png");
        assertFalse(Files.exists(root.resolve("uploads/abc.png")));
        assertDoesNotThrow(() -> storage.delete("abc.png")); // deleting twice is fine
    }

    @Test
    void missingFileIsMediaNotFound() {
        BusinessException ex = assertThrows(BusinessException.class, () -> storage.load("nope.png"));
        assertEquals(ErrorCode.MEDIA_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void blocksPathTraversalOutsideUploadDir() throws Exception {
        Files.writeString(root.resolve("secret.txt"), "secret");

        assertThrows(BusinessException.class, () -> storage.load("../secret.txt"));
        assertThrows(BusinessException.class, () -> storage.delete("../secret.txt"));
        assertThrows(BusinessException.class,
                () -> storage.store(new MockMultipartFile("file", new byte[]{1}), "../evil.png"));
        assertEquals("secret", Files.readString(root.resolve("secret.txt")));
        assertFalse(Files.exists(root.resolve("evil.png")));
    }

    @Test
    void invalidPathCharactersAreBadRequestNotServerError() {
        BusinessException ex = assertThrows(BusinessException.class, () -> storage.load("a\u0000b.png"));
        assertEquals(ErrorCode.INVALID_REQUEST, ex.getErrorCode());
    }
}
