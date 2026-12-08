package com.example.ecommerce.common.exception;

import com.example.ecommerce.common.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void oversizedUploadIs413() {
        ResponseEntity<ApiResponse<Void>> res = handler.handleMaxUploadSize(new MaxUploadSizeExceededException(5_242_880));

        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, res.getStatusCode());
        assertEquals("MEDIA_413", res.getBody().getCode());
    }

    @Test
    void multipartFailureDoesNotLeakFrameworkMessage() {
        MultipartException ex = new MultipartException("Failed to parse multipart servlet request: /tmp/tomcat.123 missing",
                new IOException("disk"));

        ResponseEntity<ApiResponse<Void>> res = handler.handleMultipart(ex);

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertEquals("Malformed multipart request", res.getBody().getMessage());
        assertFalse(res.getBody().getMessage().contains("tmp"));
    }

    @Test
    void duplicateKeyIs409WithoutDriverDetails() {
        DuplicateKeyException ex = new DuplicateKeyException(
                "E11000 duplicate key error collection: test.users index: email dup key: { email: \"a@b.c\" }");

        ResponseEntity<ApiResponse<Void>> res = handler.handleDuplicateKey(ex);

        assertEquals(HttpStatus.CONFLICT, res.getStatusCode());
        assertEquals("COMMON_409", res.getBody().getCode());
        assertFalse(res.getBody().getMessage().contains("E11000"));
    }
}
