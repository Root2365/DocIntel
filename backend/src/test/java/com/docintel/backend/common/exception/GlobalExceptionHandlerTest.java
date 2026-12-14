package com.docintel.backend.common.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(20);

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
        var response = handler.handleMaxUploadSizeExceeded(
            new MaxUploadSizeExceededException(20L * 1024 * 1024)
        );
        assertEquals(413, response.getStatusCode().value());
        assertTrue(response.getBody().message().contains("20 MB"));
        }

        @Test
        void unexpectedDataIntegrityViolationReturnsInternalServerError() {
        assertEquals(
            HttpStatus.INTERNAL_SERVER_ERROR,
            handler.handleGenericException(
                new DataIntegrityViolationException("unexpected constraint failure")
            ).getStatusCode()
        );
        }

        @Test
        void maxUploadErrorUsesConfiguredSize() {
        var response = new GlobalExceptionHandler(32).handleMaxUploadSizeExceeded(
            new MaxUploadSizeExceededException(32L * 1024 * 1024)
        );
        assertTrue(response.getBody().message().contains("32 MB"));
    }
}
