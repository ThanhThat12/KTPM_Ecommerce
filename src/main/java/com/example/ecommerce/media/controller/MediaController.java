package com.example.ecommerce.media.controller;

import com.example.ecommerce.common.response.ApiResponse;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.media.dto.MediaPageResponse;
import com.example.ecommerce.media.dto.MediaResponse;
import com.example.ecommerce.media.model.MediaAsset;
import com.example.ecommerce.media.service.MediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

@RestController
@RequestMapping("/api/media")
@RequiredArgsConstructor
public class MediaController {

    private final MediaService mediaService;

    /** ADMIN only (SecurityConfig). Max file size is configured by spring.servlet.multipart.max-file-size. */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<MediaResponse>> upload(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam("file") MultipartFile file
    ) {
        MediaResponse response = mediaService.upload(file, currentUser.getUserId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("File uploaded", response));
    }

    /** ADMIN only (SecurityConfig): media library. */
    @GetMapping
    public ResponseEntity<ApiResponse<MediaPageResponse>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(mediaService.list(page, size)));
    }

    /**
     * Public: serves the image bytes. Stored names are random UUIDs that never change,
     * so browsers may cache them for a long time. "nosniff" stops the browser from
     * guessing another content type (e.g. treating the file as HTML/JS).
     */
    @GetMapping("/files/{storedFilename}")
    public ResponseEntity<byte[]> serveFile(@PathVariable String storedFilename) {
        MediaAsset asset = mediaService.getByStoredFilename(storedFilename);
        byte[] bytes = mediaService.loadBytes(storedFilename);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(asset.getContentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
                .header("X-Content-Type-Options", "nosniff")
                .body(bytes);
    }

    /** ADMIN only (SecurityConfig). */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable String id) {
        mediaService.delete(id);
        return ResponseEntity.ok(ApiResponse.ok("Media deleted", null));
    }
}
