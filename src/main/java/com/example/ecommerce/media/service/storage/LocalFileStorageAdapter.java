package com.example.ecommerce.media.service.storage;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * Stores files on the local disk under app.media.upload-dir.
 * I/O failures are server faults: they surface as UncheckedIOException so the global handler logs them and returns 500.
 */
@Component
public class LocalFileStorageAdapter implements StorageAdapter {

    private final Path uploadRoot;

    public LocalFileStorageAdapter(@Value("${app.media.upload-dir:uploads}") String uploadDir) {
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    @Override
    public String store(MultipartFile file, String storedFilename) {
        try {
            Files.createDirectories(uploadRoot);
            Path target = resolveSafePath(storedFilename);
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            return "/api/media/files/" + storedFilename;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to store uploaded file " + storedFilename, e);
        }
    }

    @Override
    public byte[] load(String storedFilename) {
        try {
            Path target = resolveSafePath(storedFilename);
            if (!Files.exists(target)) {
                throw new BusinessException(ErrorCode.MEDIA_NOT_FOUND, "Media file not found");
            }
            return Files.readAllBytes(target);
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
