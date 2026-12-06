package com.example.ecommerce.media.service.storage;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * Stores files on the local disk under app.media.upload-dir.
 * I/O failures are server faults: they surface as UncheckedIOException so the global handler logs them and returns 500.
 */
@Slf4j
@Component
public class LocalFileStorageAdapter implements StorageAdapter {

    private final Path uploadRoot;

    public LocalFileStorageAdapter(@Value("${app.media.upload-dir:uploads}") String uploadDir) {
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    /**
     * Writes to a temp file in the same directory, then moves it into place, so a failure halfway
     * (disk full, client abort) never leaves a partial file under the final name.
     */
    @Override
    public String store(MultipartFile file, String storedFilename) {
        Path target = resolveSafePath(storedFilename);
        Path temp = null;
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(uploadRoot);
            temp = Files.createTempFile(uploadRoot, ".upload-", ".tmp");
            Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
            moveIntoPlace(temp, target);
            return "/api/media/files/" + storedFilename;
        } catch (IOException e) {
            deleteQuietly(temp);
            throw new UncheckedIOException("Failed to store uploaded file " + storedFilename, e);
        }
    }

    @Override
    public byte[] load(String storedFilename) {
        Path target = resolveSafePath(storedFilename);
        try {
            return Files.readAllBytes(target);
        } catch (NoSuchFileException e) { // also covers a delete racing with this read
            throw new BusinessException(ErrorCode.MEDIA_NOT_FOUND, "Media file not found");
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read media file " + storedFilename, e);
        }
    }

    @Override
    public void delete(String storedFilename) {
        try {
            Path target = resolveSafePath(storedFilename);
            Files.deleteIfExists(target);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to delete media file " + storedFilename, e);
        }
    }

    private static void moveIntoPlace(Path temp, Path target) throws IOException {
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("Could not remove temp upload file {}", path, e);
        }
    }

    private Path resolveSafePath(String filename) {
        Path resolved;
        try {
            resolved = uploadRoot.resolve(filename).normalize();
        } catch (InvalidPathException e) { // e.g. "a:b.png" on Windows; its message would expose the server path
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Invalid file path");
        }
        if (!resolved.startsWith(uploadRoot)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Invalid file path");
        }
        return resolved;
    }
}
