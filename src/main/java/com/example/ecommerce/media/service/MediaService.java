package com.example.ecommerce.media.service;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.media.dto.MediaPageResponse;
import com.example.ecommerce.media.dto.MediaResponse;
import com.example.ecommerce.media.model.MediaAsset;
import com.example.ecommerce.media.repository.MediaRepository;
import com.example.ecommerce.media.service.storage.StorageAdapter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MediaService {

    private static final int MAX_PAGE_SIZE = 100;

    private final MediaRepository mediaRepository;
    private final StorageAdapter storageAdapter;

    /**
     * Upload flow: validate not empty -> detect the real image type from magic bytes ->
     * generate a random UUID file name with the extension of the DETECTED type ->
     * store through the StorageAdapter -> save metadata to MongoDB.
     * The client-supplied Content-Type and file name are never trusted.
     */
    public MediaResponse upload(MultipartFile file, String userId) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Uploaded file must not be empty");
        }

        ImageType imageType = ImageType.detect(readHeader(file))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_MEDIA_FILE,
                        "Only real JPEG, PNG, WEBP and GIF images are allowed"));

        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload";
        String storedFilename = UUID.randomUUID() + imageType.extension();

        String url = storageAdapter.store(file, storedFilename);

        MediaAsset asset = MediaAsset.builder()
                .originalFilename(originalName)
                .storedFilename(storedFilename)
                .contentType(imageType.mimeType())
                .sizeBytes(file.getSize())
                .url(url)
                .uploadedByUserId(userId)
                .build();

        return MediaResponse.from(mediaRepository.save(asset));
    }

    /** Newest uploads first, for the Admin media library. */
    public MediaPageResponse list(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Page<MediaAsset> result = mediaRepository.findAll(
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));
        return new MediaPageResponse(
                result.getContent().stream().map(MediaResponse::from).toList(),
                safePage,
                safeSize,
                result.getTotalElements(),
                result.getTotalPages()
        );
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
            return in.readNBytes(ImageType.SIGNATURE_LENGTH);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Could not read uploaded file");
        }
    }
}
