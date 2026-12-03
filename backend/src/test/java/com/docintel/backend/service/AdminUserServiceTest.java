package com.docintel.backend.service;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import com.docintel.backend.common.exception.BadRequestException;
import com.docintel.backend.entity.Role;
import com.docintel.backend.entity.User;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.repository.ChatMessageRepository;
import com.docintel.backend.repository.ChatSessionRepository;
import com.docintel.backend.repository.PdfDataRepository;
import com.docintel.backend.repository.PdfRepository;
import com.docintel.backend.repository.UserRepository;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminUserServiceTest {

    private UserRepository userRepository;
    private PdfRepository pdfRepository;
    private PdfDataRepository pdfDataRepository;
    private ChatSessionRepository chatSessionRepository;
    private ChatMessageRepository chatMessageRepository;
    private PdfProcessingService pdfProcessingService;
    private AdminUserService adminUserService;
    private User administrator;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        pdfRepository = mock(PdfRepository.class);
        pdfDataRepository = mock(PdfDataRepository.class);
        chatSessionRepository = mock(ChatSessionRepository.class);
        chatMessageRepository = mock(ChatMessageRepository.class);
        pdfProcessingService = mock(PdfProcessingService.class);
        adminUserService = new AdminUserService(
                userRepository,
                pdfRepository,
                pdfDataRepository,
                chatSessionRepository,
                chatMessageRepository,
                pdfProcessingService
        );
        ReflectionTestUtils.setField(
                adminUserService,
                "bootstrapAdminEmail",
                "test@gmail.com"
        );

        administrator = User.builder()
                .id(1L)
                .name("Administrator")
                .email("admin@example.com")
                .role(Role.ADMIN)
                .build();
        when(userRepository.findByEmailIgnoreCase("admin@example.com"))
                .thenReturn(Optional.of(administrator));
    }

    @Test
    void promotesUserWhenCurrentAccountIsAdministrator() {
        User user = User.builder()
                .id(2L)
                .name("User")
                .email("user@example.com")
                .role(Role.USER)
                .build();
        when(userRepository.findById(2L)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        var updated = adminUserService.updateRole(2L, Role.ADMIN, administrator.getEmail());

        assertEquals(Role.ADMIN, updated.role());
        verify(userRepository).save(user);
    }

    @Test
    void rejectsChangingOwnRole() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(administrator));

        assertThrows(
                BadRequestException.class,
                () -> adminUserService.updateRole(1L, Role.USER, administrator.getEmail())
        );

        verify(userRepository, never()).save(administrator);
    }

    @Test
    void protectsBootstrapAdministratorFromDemotion() {
        User bootstrapAdmin = User.builder()
                .id(3L)
                .name("Bootstrap")
                .email("test@gmail.com")
                .role(Role.ADMIN)
                .build();
        when(userRepository.findById(3L)).thenReturn(Optional.of(bootstrapAdmin));

        assertThrows(
                BadRequestException.class,
                () -> adminUserService.updateRole(3L, Role.USER, administrator.getEmail())
        );

        verify(userRepository, never()).save(bootstrapAdmin);
    }

    @Test
    void checksCurrentDatabaseRoleRatherThanRelyingOnlyOnJwtRole() {
        User demotedUser = User.builder()
                .id(4L)
                .email("admin@example.com")
                .role(Role.USER)
                .build();
        when(userRepository.findByEmailIgnoreCase("admin@example.com"))
                .thenReturn(Optional.of(demotedUser));

        assertThrows(
                AccessDeniedException.class,
                () -> adminUserService.getUsers("admin@example.com")
        );
    }

    @Test
    void deletesOwnedPdfDataAndChatHistoryBeforeUser() {
        User user = User.builder()
                .id(2L)
                .email("user@example.com")
                .role(Role.USER)
                .build();
        PdfDocument document = PdfDocument.builder().id(20L).build();
        when(userRepository.findById(2L)).thenReturn(Optional.of(user));
        when(pdfRepository.findByOwner_IdOrderByUploadedAtDesc(2L))
                .thenReturn(java.util.List.of(document));

        TransactionSynchronizationManager.initSynchronization();
        try {
            adminUserService.deleteUser(2L, administrator.getEmail());

            var order = org.mockito.Mockito.inOrder(
                    pdfProcessingService,
                    pdfDataRepository,
                    pdfRepository,
                    chatMessageRepository,
                    chatSessionRepository,
                    userRepository
            );
            order.verify(pdfProcessingService).cancelAndCleanup(20L);
            order.verify(pdfDataRepository).deleteById(20L);
            order.verify(pdfRepository).deleteById(20L);
            order.verify(chatMessageRepository).deleteByUserId(2L);
            order.verify(chatSessionRepository).deleteByUserId(2L);
            order.verify(userRepository).delete(user);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void blocksDeletingSelfAndBootstrapAdministrator() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(administrator));
        User bootstrapAdmin = User.builder()
                .id(3L)
                .email("test@gmail.com")
                .role(Role.ADMIN)
                .build();
        when(userRepository.findById(3L)).thenReturn(Optional.of(bootstrapAdmin));

        assertThrows(
                BadRequestException.class,
                () -> adminUserService.deleteUser(1L, administrator.getEmail())
        );
        assertThrows(
                BadRequestException.class,
                () -> adminUserService.deleteUser(3L, administrator.getEmail())
        );

        verify(pdfProcessingService, never()).cancelAndCleanup(org.mockito.ArgumentMatchers.any());
        verify(userRepository, never()).delete(org.mockito.ArgumentMatchers.any(User.class));
    }
}
