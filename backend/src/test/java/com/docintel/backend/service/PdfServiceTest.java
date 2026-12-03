package com.docintel.backend.service;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.docintel.backend.entity.PdfDocument;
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
        when(userRepository.findByEmail("admin@example.com"))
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
}
