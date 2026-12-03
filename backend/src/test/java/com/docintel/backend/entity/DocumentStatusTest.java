package com.docintel.backend.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentStatusTest {

    @Test
    void storesDocumentStatusesAsStringEnums() throws NoSuchFieldException {
        Field statusField = PdfDocument.class.getDeclaredField("status");

        assertEquals(EnumType.STRING, statusField.getAnnotation(Enumerated.class).value());
        assertEquals(
                List.of("PENDING", "PROCESSING", "READY", "FAILED"),
                java.util.Arrays.stream(DocumentStatus.values()).map(Enum::name).toList()
        );
    }
}
