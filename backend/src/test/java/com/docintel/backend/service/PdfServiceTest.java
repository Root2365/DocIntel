package com.docintel.backend.service;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.docintel.backend.common.exception.BadRequestException;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.entity.DocumentStatus;
import com.docintel.backend.entity.Role;
import com.docintel.backend.entity.User;
import com.docintel.backend.repository.PdfDataRepository;
import com.docintel.backend.repository.PdfRepository;
import com.docintel.backend.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class PdfServiceTest {

    @AfterEach
    void clearRequestAndTransactionContext() {
        SecurityContextHolder.clearContext();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void administratorCanDeleteAnotherUsersPdfAndItsStoredData() {
        PdfRepository pdfRepository = mock(PdfRepository.class);
        PdfDataRepository pdfDataRepository = mock(PdfDataRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        PdfProcessingService processingService = mock(PdfProcessingService.class);
        PdfService pdfService = new PdfService(
                pdfRepository, pdfDataRepository, userRepository, processingService
        );
        User administrator = User.builder()
                .id(1L)
                .email("admin@example.com")
                .role(Role.ADMIN)
                .build();
        User owner = User.builder()
                .id(2L)
                .email("owner@example.com")
                .role(Role.USER)
                .build();
        PdfDocument document = PdfDocument.builder()
                .id(42L)
                .owner(owner)
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("admin@example.com", "", "ROLE_ADMIN")
        );
        when(userRepository.findByEmailIgnoreCase("admin@example.com"))
                .thenReturn(Optional.of(administrator));
        when(pdfRepository.findById(42L)).thenReturn(Optional.of(document));
        TransactionSynchronizationManager.initSynchronization();

        pdfService.delete(42L);

        var deletionOrder = inOrder(processingService, pdfDataRepository, pdfRepository);
        deletionOrder.verify(processingService).cancelAndCleanup(42L);
        deletionOrder.verify(pdfDataRepository).deleteById(42L);
        deletionOrder.verify(pdfRepository).delete(document);

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
        verify(processingService).completeDeletion(42L);
    }

    @Test
    void rejectsUploadsLargerThanTwentyMegabytes() {
        PdfService pdfService = new PdfService(
                mock(PdfRepository.class),
                mock(PdfDataRepository.class),
                mock(UserRepository.class),
                mock(PdfProcessingService.class)
        );
        MockMultipartFile oversized = new MockMultipartFile(
                "file",
                "large.pdf",
                "application/pdf",
                new byte[20 * 1024 * 1024 + 1]
        );

        org.junit.jupiter.api.Assertions.assertThrows(
                BadRequestException.class,
                () -> pdfService.upload(oversized)
        );
    }

    @Test
    void retryCleansPartialIndexResetsFailedStatusAndSchedulesAfterCommit() {
        PdfRepository pdfRepository = mock(PdfRepository.class);
        PdfDataRepository pdfDataRepository = mock(PdfDataRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        PdfProcessingService processingService = mock(PdfProcessingService.class);
        PdfService pdfService = new PdfService(
                pdfRepository, pdfDataRepository, userRepository, processingService
        );
        User owner = User.builder().id(5L).email("owner@example.com").role(Role.USER).build();
        PdfDocument failedDocument = PdfDocument.builder()
                .id(73L)
                .owner(owner)
                .status(DocumentStatus.FAILED)
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("owner@example.com", "", "ROLE_USER")
        );
        when(userRepository.findByEmailIgnoreCase("owner@example.com"))
                .thenReturn(Optional.of(owner));
        when(pdfRepository.findById(73L)).thenReturn(Optional.of(failedDocument));
        when(pdfDataRepository.existsById(73L)).thenReturn(true);
        when(pdfRepository.resetFailedDocument(73L)).thenReturn(1);
        TransactionSynchronizationManager.initSynchronization();

        pdfService.retry(73L);

        var retryOrder = inOrder(processingService, pdfRepository);
        retryOrder.verify(processingService).cleanupPartialIndex(73L);
        retryOrder.verify(pdfRepository).resetFailedDocument(73L);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
        verify(processingService).processPdfAsync(73L);
        verify(pdfRepository, never()).updateStatusById(73L, DocumentStatus.PROCESSING);
    }
}
