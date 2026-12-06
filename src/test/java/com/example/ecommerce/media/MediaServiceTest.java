package com.example.ecommerce.media;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.media.dto.MediaResponse;
import com.example.ecommerce.media.model.MediaAsset;
import com.example.ecommerce.media.repository.MediaRepository;
import com.example.ecommerce.media.service.ImageType;
import com.example.ecommerce.media.service.MediaService;
import com.example.ecommerce.media.service.storage.LocalFileStorageAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MediaServiceTest {

    private static final byte[] PNG_BYTES = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 1, 2, 3};
    private static final byte[] JPEG_BYTES = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1};
    private static final byte[] WEBP_BYTES = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);

    @TempDir
    Path uploadDir;

    private MediaRepository repository;
    private LocalFileStorageAdapter storage;
    private MediaService service;

    @BeforeEach
    void setUp() {
        repository = mock(MediaRepository.class);
        when(repository.save(any(MediaAsset.class))).thenAnswer(inv -> inv.getArgument(0));
        storage = new LocalFileStorageAdapter(uploadDir.toString());
        service = new MediaService(repository, storage);
    }

    @Test
    void detectsImageTypesFromMagicBytes() {
        assertEquals(Optional.of(ImageType.PNG), ImageType.detect(PNG_BYTES));
        assertEquals(Optional.of(ImageType.JPEG), ImageType.detect(JPEG_BYTES));
        assertEquals(Optional.of(ImageType.WEBP), ImageType.detect(WEBP_BYTES));
        assertEquals(Optional.of(ImageType.GIF), ImageType.detect("GIF89a....".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(Optional.empty(), ImageType.detect("<html>".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void uploadStoresFileUsingDetectedTypeNotClientValues() throws Exception {
        // Client lies: says GIF and names it .html, but bytes are a real PNG.
        MockMultipartFile file = new MockMultipartFile("file", "evil.html", "image/gif", PNG_BYTES);

        MediaResponse res = service.upload(file, "admin");

        assertEquals("image/png", res.contentType());
        assertTrue(res.storedFilename().endsWith(".png"));
        assertTrue(res.url().startsWith("/api/media/files/"));
        assertArrayEquals(PNG_BYTES, Files.readAllBytes(uploadDir.resolve(res.storedFilename())));
    }

    @Test
    void rejectsFakeImageWithSpoofedContentType() {
        MockMultipartFile fake = new MockMultipartFile("file", "photo.png", "image/png",
                "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.upload(fake, "admin"));
        assertEquals(ErrorCode.INVALID_MEDIA_FILE, ex.getErrorCode());
    }

    @Test
    void rejectsEmptyFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "a.png", "image/png", new byte[0]);
        assertThrows(BusinessException.class, () -> service.upload(empty, "admin"));
    }

    @Test
    void storageBlocksPathTraversal() {
        assertThrows(BusinessException.class, () -> storage.load("../../etc/passwd"));
        assertThrows(BusinessException.class, () -> storage.delete("..\\..\\secret.txt"));
    }

    @Test
    void deleteRemovesFileAndMetadata() throws Exception {
        MediaResponse res = service.upload(new MockMultipartFile("file", "a.jpg", "image/jpeg", JPEG_BYTES), "admin");
        MediaAsset asset = MediaAsset.builder().storedFilename(res.storedFilename()).build();
        when(repository.findById("m1")).thenReturn(Optional.of(asset));

        service.delete("m1");

        assertFalse(Files.exists(uploadDir.resolve(res.storedFilename())));
    }
}
