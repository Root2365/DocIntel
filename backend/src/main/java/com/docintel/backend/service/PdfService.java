
package com.docintel.backend.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.docintel.backend.common.exception.BadRequestException;
import com.docintel.backend.common.exception.ConflictException;
import com.docintel.backend.common.exception.ResourceNotFoundException;
import com.docintel.backend.dto.AdminPdfResponse;
import com.docintel.backend.entity.DocumentStatus;
import com.docintel.backend.entity.PdfData;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.entity.Role;
import com.docintel.backend.entity.User;
import com.docintel.backend.repository.PdfDataRepository;
import com.docintel.backend.repository.PdfRepository;
import com.docintel.backend.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PdfService {

        private static final long PROCESSING_TIMEOUT_MINUTES = 15;

    private static final byte[] PDF_HEADER = {
            '%', 'P', 'D', 'F', '-'
    };

    private final PdfRepository pdfRepository;
    private final PdfDataRepository pdfDataRepository;
    private final UserRepository userRepository;
    private final PdfProcessingService pdfProcessingService;

    @Transactional
    public PdfDocument upload(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new BadRequestException(
                    "The uploaded file is empty."
            );
        }

        if (!isPdf(file)) {
            throw new BadRequestException(
                    "The uploaded file is not a PDF."
            );
        }

        User owner = getAuthenticatedUser();

        String storedFileName = UUID.randomUUID() + ".pdf";

        byte[] fileData;
        try {
            fileData = file.getBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException(
                    "Could not read the uploaded PDF",
                    ex
            );
        }

        PdfDocument document = PdfDocument.builder()
                .fileName(
                        file.getOriginalFilename() == null
                                ? storedFileName
                                : file.getOriginalFilename()
                )
                .storagePath("database:document/" + storedFileName)
                .contentType("application/pdf")
                .fileSize((long) fileData.length)
                .status(DocumentStatus.PENDING)
                .owner(owner)
                .build();

        PdfDocument saved = pdfRepository.saveAndFlush(document);
        pdfDataRepository.saveAndFlush(new PdfData(saved.getId(), fileData));

        // Start PDF processing only after the database commits.
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCommit() {

                        pdfProcessingService.processPdfAsync(saved.getId());
                    }
                }
        );

        return saved;
    }

        @Transactional
    public List<PdfDocument> getUserDocuments() {

                failTimedOutProcessingDocuments();

        User user = getAuthenticatedUser();

        return pdfRepository
                .findByOwner_IdOrderByUploadedAtDesc(
                        user.getId()
                );
    }

        @Transactional
    public List<AdminPdfResponse> getAllDocumentsForAdmin() {

                failTimedOutProcessingDocuments();

        requireAdmin(getAuthenticatedUser());

        return pdfRepository.findAllByOrderByUploadedAtDesc()
                .stream()
                .map(AdminPdfResponse::from)
                .toList();
    }

        @Transactional
    public PdfDocument getDocumentMetadata(
            Long documentId
    ) {

        failTimedOutProcessingDocuments();
        return getAccessibleDocument(documentId);
    }

    @Transactional(readOnly = true)
    public Resource loadFileAsResource(
            Long documentId
    ) {

        PdfDocument document =
                getAccessibleDocument(documentId);

        byte[] fileData = pdfDataRepository.findById(document.getId())
                .map(PdfData::getData)
                .orElseThrow(() -> new ResourceNotFoundException("PDF file not found."));
        return new ByteArrayResource(fileData);
    }

    @Transactional
    public void delete(Long documentId) {

        PdfDocument document =
                getAccessibleDocument(documentId);

        pdfProcessingService.cancelAndCleanup(document.getId());

        pdfDataRepository.deleteById(document.getId());
        pdfRepository.delete(document);

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        pdfProcessingService.completeDeletion(document.getId());
                    }
                }
        );
    }

    @Transactional
    public void retry(Long documentId) {
                failTimedOutProcessingDocuments();
        PdfDocument document = getAccessibleDocument(documentId);
        if (document.getStatus() != DocumentStatus.FAILED) {
            throw new ConflictException("Only failed documents can be retried.");
        }
        if (!pdfDataRepository.existsById(documentId)) {
            throw new ResourceNotFoundException("Stored PDF data not found.");
        }

        pdfProcessingService.cleanupPartialIndex(documentId);
        if (pdfRepository.resetFailedDocument(documentId) != 1) {
            throw new ConflictException("The document is no longer available for retry.");
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        pdfProcessingService.processPdfAsync(documentId);
                    }
                }
        );
    }

        private void failTimedOutProcessingDocuments() {
                pdfRepository.failTimedOutProcessingDocuments(
                                LocalDateTime.now().minusMinutes(PROCESSING_TIMEOUT_MINUTES)
                );
        }

    private PdfDocument getAccessibleDocument(
            Long documentId
    ) {

        PdfDocument document = pdfRepository.findById(documentId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "PDF document not found."
                        ));

        User requester = getAuthenticatedUser();

        if (requester.getRole() != Role.ADMIN
                && !document.getOwner()
                .getId()
                .equals(requester.getId())) {

            throw new AccessDeniedException(
                    "You do not have permission to access this PDF document."
            );
        }

        return document;
    }

    private User getAuthenticatedUser() {

        Authentication authentication =
                SecurityContextHolder
                        .getContext()
                        .getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal()
                instanceof String email)) {

            throw new AccessDeniedException(
                    "Authentication is required."
            );
        }

        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() ->
                        new AccessDeniedException(
                                "The authenticated user could not be found."
                        ));
    }

    private void requireAdmin(User user) {

        if (user.getRole() != Role.ADMIN) {

            throw new AccessDeniedException(
                    "Only administrators can access all PDF documents."
            );
        }
    }

    private boolean isPdf(MultipartFile file) {

        try (InputStream input =
                     file.getInputStream()) {

            byte[] header =
                    input.readNBytes(
                            PDF_HEADER.length
                    );

            return java.util.Arrays.equals(
                    header,
                    PDF_HEADER
            );

        } catch (IOException ex) {

            throw new UncheckedIOException(
                    "Could not read the uploaded file",
                    ex
            );
        }
    }
}
