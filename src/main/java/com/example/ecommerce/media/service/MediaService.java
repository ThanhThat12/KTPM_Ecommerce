package com.example.ecommerce.media.service;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.media.dto.MediaResponse;
import com.example.ecommerce.media.model.MediaAsset;
import com.example.ecommerce.media.repository.MediaRepository;
import com.example.ecommerce.media.service.storage.StorageAdapter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MediaService {

    private final MediaRepository mediaRepository;
    private final StorageAdapter storageAdapter;

    /** The real image type comes from the file's magic bytes, never from the client's Content-Type or name. */
    public MediaResponse upload(MultipartFile file, String userId) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Uploaded file must not be empty");
        }
        ImageType type = ImageType.detect(readHeader(file))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_MEDIA_FILE));

        String storedFilename = UUID.randomUUID() + type.extension();
        String url = storageAdapter.store(file, storedFilename);

        MediaAsset asset = MediaAsset.builder()
                .originalFilename(file.getOriginalFilename())
                .storedFilename(storedFilename)
                .contentType(type.mimeType())
                .sizeBytes(file.getSize())
                .url(url)
                .uploadedByUserId(userId)
                .build();
        try {
            return MediaResponse.from(mediaRepository.save(asset));
        } catch (RuntimeException ex) {
            storageAdapter.delete(storedFilename); // no metadata -> the file could never be served or deleted
            throw ex;
        }
    }

    public MediaAsset getByStoredFilename(String storedFilename) {
        return mediaRepository.findByStoredFilename(storedFilename)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_NOT_FOUND));
    }

    public byte[] loadBytes(String storedFilename) {
        return storageAdapter.load(storedFilename);
    }

    public void delete(String mediaId) {
        MediaAsset asset = mediaRepository.findById(mediaId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_NOT_FOUND));
        storageAdapter.delete(asset.getStoredFilename());
        mediaRepository.delete(asset);
    }

    private byte[] readHeader(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(ImageType.HEADER_LENGTH);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Could not read uploaded file");
        }
    }
}
