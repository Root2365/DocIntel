
package com.docintel.backend.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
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

import com.docintel.backend.Common.Exception.BadRequestException;
import com.docintel.backend.Common.Exception.ResourceNotFoundException;
import com.docintel.backend.Dto.AdminPdfResponse;
import com.docintel.backend.Entity.PdfData;
import com.docintel.backend.Entity.PdfDocument;
import com.docintel.backend.Entity.Role;
import com.docintel.backend.Entity.User;
import com.docintel.backend.Repository.DocumentChunkRepository;
import com.docintel.backend.Repository.PdfDataRepository;
import com.docintel.backend.Repository.PdfRepository;
import com.docintel.backend.Repository.UserRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.vectorstore.VectorStore;

@Service
@RequiredArgsConstructor
public class PdfService {

    private static final byte[] PDF_HEADER = {
            '%', 'P', 'D', 'F', '-'
    };

    private final PdfRepository pdfRepository;
    private final PdfDataRepository pdfDataRepository;
    private final UserRepository userRepository;
    private final PdfProcessingService pdfProcessingService;
    private final DocumentChunkRepository documentChunkRepository;
    private final VectorStore vectorStore;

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
                .status("PENDING")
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

    @Transactional(readOnly = true)
    public List<PdfDocument> getUserDocuments() {

        User user = getAuthenticatedUser();

        return pdfRepository
                .findByOwner_IdOrderByUploadedAtDesc(
                        user.getId()
                );
    }

    @Transactional(readOnly = true)
    public List<AdminPdfResponse> getAllDocumentsForAdmin() {

        requireAdmin(getAuthenticatedUser());

        return pdfRepository.findAllByOrderByUploadedAtDesc()
                .stream()
                .map(AdminPdfResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PdfDocument getDocumentMetadata(
            Long documentId
    ) {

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

        List<String> vectorIds =
                documentChunkRepository
                        .findByDocument_IdOrderByChunkIndexAsc(document.getId())
                        .stream()
                        .map(chunk -> VectorStoreDocumentId.fromChunkId(chunk.getId()))
                        .toList();

        if (!vectorIds.isEmpty()) {
            vectorStore.delete(vectorIds);
        }

        documentChunkRepository.deleteByDocument_Id(document.getId());

        pdfDataRepository.deleteById(document.getId());
        pdfRepository.delete(document);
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

        return userRepository.findByEmail(email)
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
