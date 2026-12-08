package com.docintel.backend.common.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void duplicateRegistrationReturnsConflict() {
        assertEquals(
                HttpStatus.CONFLICT,
                handler.handleConflict(new ConflictException("Email is already registered."))
                        .getStatusCode()
        );
    }

    @Test
    void oversizedMultipartRequestReturnsPayloadTooLarge() {
        assertEquals(
                HttpStatus.PAYLOAD_TOO_LARGE,
                handler.handleMaxUploadSizeExceeded(
                        new MaxUploadSizeExceededException(20L * 1024 * 1024)
                ).getStatusCode()
        );
    }
}
