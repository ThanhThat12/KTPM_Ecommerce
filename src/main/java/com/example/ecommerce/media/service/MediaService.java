package com.example.ecommerce.media.service;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.media.dto.MediaResponse;
import com.example.ecommerce.media.model.MediaAsset;
import com.example.ecommerce.media.repository.MediaRepository;
import com.example.ecommerce.media.service.storage.StorageAdapter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaService {

    static final int MAX_ORIGINAL_FILENAME_LENGTH = 255;

    private final MediaRepository mediaRepository;
    private final StorageAdapter storageAdapter;

    /**
     * The real image type comes from the file's magic bytes, never from the client's Content-Type or file name,
     * so a script renamed to photo.png is rejected and the stored name/extension cannot be chosen by the client.
     */
    public MediaResponse upload(MultipartFile file, String userId) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Uploaded file must not be empty");
        }
        ImageType type = ImageType.detect(readHeader(file))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_MEDIA_FILE));

        String storedFilename = UUID.randomUUID() + type.extension();
        String url = storageAdapter.store(file, storedFilename);

        MediaAsset asset = MediaAsset.builder()
                .originalFilename(cleanOriginalFilename(file.getOriginalFilename()))
                .storedFilename(storedFilename)
                .contentType(type.mimeType())
                .sizeBytes(file.getSize())
                .url(url)
                .uploadedByUserId(userId)
                .build();
        MediaAsset saved;
        try {
            saved = mediaRepository.save(asset);
        } catch (RuntimeException ex) {
            // Without metadata the file could never be served or deleted, so remove it.
            // A cleanup failure must not hide the original error.
            try {
                storageAdapter.delete(storedFilename);
            } catch (RuntimeException cleanupError) {
                ex.addSuppressed(cleanupError);
            }
            throw ex;
        }
        return MediaResponse.from(saved); // outside the try: the record exists now, so the file must stay
    }

    public MediaAsset getByStoredFilename(String storedFilename) {
        return mediaRepository.findByStoredFilename(storedFilename)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_NOT_FOUND));
    }

    public byte[] loadBytes(String storedFilename) {
        return storageAdapter.load(storedFilename);
    }

    /**
     * Metadata first: once it is gone the asset no longer exists for clients. If removing the file then fails,
     * only an unreachable orphan file is left (logged), instead of a record pointing at a missing file.
     */
    public void delete(String mediaId) {
        MediaAsset asset = mediaRepository.findById(mediaId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_NOT_FOUND));
        mediaRepository.delete(asset);
        try {
            storageAdapter.delete(asset.getStoredFilename());
        } catch (RuntimeException ex) {
            log.warn("Media {} deleted but its file {} could not be removed", mediaId, asset.getStoredFilename(), ex);
        }
    }

    private byte[] readHeader(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(ImageType.HEADER_LENGTH);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read uploaded file", e); // server-side: 500 + logged
        }
    }

    /** Display only. Some browsers send a full client path ("C:\\fakepath\\a.png"); keep the last segment. */
    static String cleanOriginalFilename(String name) {
        if (name == null || name.isBlank()) {
            return "upload";
        }
        String base = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1).strip();
        if (base.isEmpty()) {
            return "upload";
        }
        return base.length() > MAX_ORIGINAL_FILENAME_LENGTH ? base.substring(0, MAX_ORIGINAL_FILENAME_LENGTH) : base;
    }
}
