package com.docintel.backend.dto;

import java.time.LocalDateTime;

import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.entity.DocumentStatus;

public record PdfResponse(
        Long id,
        String fileName,
        String contentType,
        Long fileSize,
        DocumentStatus status,
        LocalDateTime uploadedAt,
        Long ownerId
) {

    public static PdfResponse from(PdfDocument document) {
        return new PdfResponse(
                document.getId(),
                document.getFileName(),
                document.getContentType(),
                document.getFileSize(),
                document.getStatus(),
                document.getUploadedAt(),
                document.getOwner().getId()
        );
    }
}
