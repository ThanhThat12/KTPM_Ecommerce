package com.example.ecommerce.media.controller;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.exception.GlobalExceptionHandler;
import com.example.ecommerce.media.model.MediaAsset;
import com.example.ecommerce.media.service.MediaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Web layer only (no security filter chain): routing, headers and how errors are mapped to responses. */
class MediaControllerTest {

    private MediaService mediaService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mediaService = mock(MediaService.class);
        mvc = MockMvcBuilders.standaloneSetup(new MediaController(mediaService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void servesFileWithStoredTypeCacheAndNosniff() throws Exception {
        when(mediaService.getByStoredFilename("a.png"))
                .thenReturn(MediaAsset.builder().storedFilename("a.png").contentType("image/png").build());
        when(mediaService.loadBytes("a.png")).thenReturn(new byte[]{1, 2, 3});

        mvc.perform(get("/api/media/files/a.png"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(new byte[]{1, 2, 3}))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", "max-age=2592000, public"));
    }

    @Test
    void unknownFileReturns404() throws Exception {
        when(mediaService.getByStoredFilename("x.png")).thenThrow(new BusinessException(ErrorCode.MEDIA_NOT_FOUND));

        mvc.perform(get("/api/media/files/x.png"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEDIA_404"));
    }

    @Test
    void jsonBodyToUploadReturns415NotServerError() throws Exception {
        mvc.perform(post("/api/media/upload").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("COMMON_415"));
    }

    @Test
    void uploadWithoutFilePartReturns400() throws Exception {
        mvc.perform(multipart("/api/media/upload").param("other", "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_400"))
                .andExpect(jsonPath("$.message").value("Required part 'file' is missing"));
    }
}
