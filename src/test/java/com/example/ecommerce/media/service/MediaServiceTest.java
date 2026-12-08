package com.example.ecommerce.media.service;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.media.dto.MediaResponse;
import com.example.ecommerce.media.model.MediaAsset;
import com.example.ecommerce.media.repository.MediaRepository;
import com.example.ecommerce.media.service.storage.LocalFileStorageAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MediaServiceTest {

    @TempDir
    Path uploadDir;

    private MediaRepository repository;
    private LocalFileStorageAdapter storage;
    private MediaService service;

    @BeforeEach
    void setUp() {
        repository = mock(MediaRepository.class);
        when(repository.save(any(MediaAsset.class))).thenAnswer(inv -> inv.getArgument(0));
        storage = spy(new LocalFileStorageAdapter(uploadDir.toString()));
        service = new MediaService(repository, storage);
    }

    @Test
    void uploadUsesDetectedTypeNotClientValues() throws IOException {
        // Client lies: claims GIF and names it .html, but the bytes are a real PNG.
        MockMultipartFile file = new MockMultipartFile("file", "evil.html", "image/gif", ImageTypeTest.PNG);

        MediaResponse res = service.upload(file, "admin-1");

        assertEquals("image/png", res.contentType());
        assertTrue(res.storedFilename().matches("[0-9a-f-]{36}\\.png"));
        assertEquals("/api/media/files/" + res.storedFilename(), res.url());
        assertEquals("evil.html", res.originalFilename());
        assertArrayEquals(ImageTypeTest.PNG, Files.readAllBytes(uploadDir.resolve(res.storedFilename())));
    }

    @Test
    void rejectsScriptDisguisedAsImageAndStoresNothing() throws IOException {
        MockMultipartFile fake = new MockMultipartFile("file", "photo.png", "image/png",
                "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.upload(fake, "admin-1"));

        assertEquals(ErrorCode.INVALID_MEDIA_FILE, ex.getErrorCode());
        assertNoFilesStored();
        verify(repository, never()).save(any());
    }

    @Test
    void rejectsMissingOrEmptyFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "a.png", "image/png", new byte[0]);

        assertEquals(ErrorCode.INVALID_REQUEST,
                assertThrows(BusinessException.class, () -> service.upload(empty, "admin-1")).getErrorCode());
        assertEquals(ErrorCode.INVALID_REQUEST,
                assertThrows(BusinessException.class, () -> service.upload(null, "admin-1")).getErrorCode());
    }

    @Test
    void removesStoredFileWhenSavingMetadataFails() throws IOException {
        when(repository.save(any(MediaAsset.class))).thenThrow(new IllegalStateException("db down"));
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", ImageTypeTest.JPEG);

        assertThrows(IllegalStateException.class, () -> service.upload(file, "admin-1"));

        assertNoFilesStored();
    }

    @Test
    void cleanupFailureDoesNotHideOriginalSaveError() {
        IllegalStateException dbError = new IllegalStateException("db down");
        when(repository.save(any(MediaAsset.class))).thenThrow(dbError);
        doThrow(new IllegalStateException("disk error")).when(storage).delete(any());
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", ImageTypeTest.JPEG);

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> service.upload(file, "admin-1"));

        assertEquals(dbError, thrown);
        assertEquals("disk error", thrown.getSuppressed()[0].getMessage());
    }

    @Test
    void keepsFileOnceMetadataIsSaved() throws IOException {
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", ImageTypeTest.JPEG);

        MediaResponse res = service.upload(file, "admin-1");

        verify(storage, never()).delete(any());
        assertTrue(Files.exists(uploadDir.resolve(res.storedFilename())));
    }

    @Test
    void deleteRemovesMetadataThenFile() {
        MediaResponse res = service.upload(new MockMultipartFile("file", "a.jpg", "image/jpeg", ImageTypeTest.JPEG), "admin-1");
        MediaAsset asset = MediaAsset.builder().storedFilename(res.storedFilename()).build();
        when(repository.findById("m1")).thenReturn(Optional.of(asset));

        service.delete("m1");

        InOrder order = inOrder(repository, storage);
        order.verify(repository).delete(asset);
        order.verify(storage).delete(res.storedFilename());
        assertFalse(Files.exists(uploadDir.resolve(res.storedFilename())));
    }

    @Test
    void deleteStillSucceedsWhenFileRemovalFails() {
        MediaAsset asset = MediaAsset.builder().storedFilename("x.png").build();
        when(repository.findById("m1")).thenReturn(Optional.of(asset));
        doThrow(new IllegalStateException("disk error")).when(storage).delete("x.png");

        assertDoesNotThrow(() -> service.delete("m1"));
        verify(repository).delete(asset);
    }

    @Test
    void unknownMediaIsNotFound() {
        when(repository.findById("missing")).thenReturn(Optional.empty());
        when(repository.findByStoredFilename("missing.png")).thenReturn(Optional.empty());

        assertEquals(ErrorCode.MEDIA_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.delete("missing")).getErrorCode());
        assertEquals(ErrorCode.MEDIA_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.getByStoredFilename("missing.png")).getErrorCode());
    }

    @Test
    void cleansOriginalFilenameForDisplay() {
        assertEquals("a.png", MediaService.cleanOriginalFilename("C:\\fakepath\\a.png"));
        assertEquals("b.jpg", MediaService.cleanOriginalFilename("../../b.jpg"));
        assertEquals("upload", MediaService.cleanOriginalFilename(null));
        assertEquals("upload", MediaService.cleanOriginalFilename("   "));
        assertEquals("upload", MediaService.cleanOriginalFilename("dir/"));
        assertEquals(MediaService.MAX_ORIGINAL_FILENAME_LENGTH,
                MediaService.cleanOriginalFilename("x".repeat(1000) + ".png").length());
    }

    private void assertNoFilesStored() throws IOException {
        if (Files.exists(uploadDir)) {
            try (Stream<Path> files = Files.list(uploadDir)) {
                assertEquals(0, files.count());
            }
        }
    }
}
