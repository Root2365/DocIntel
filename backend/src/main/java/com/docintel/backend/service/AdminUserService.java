package com.docintel.backend.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.docintel.backend.common.exception.BadRequestException;
import com.docintel.backend.common.exception.ResourceNotFoundException;
import com.docintel.backend.dto.AdminUserResponse;
import com.docintel.backend.entity.Role;
import com.docintel.backend.entity.User;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.repository.ChatMessageRepository;
import com.docintel.backend.repository.ChatSessionRepository;
import com.docintel.backend.repository.PdfDataRepository;
import com.docintel.backend.repository.PdfRepository;
import com.docintel.backend.repository.UserRepository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final PdfRepository pdfRepository;
    private final PdfDataRepository pdfDataRepository;
    private final ChatSessionRepository chatSessionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final PdfProcessingService pdfProcessingService;

    @Value("${admin.bootstrap.email:${ADMIN_BOOTSTRAP_EMAIL:}}")
    private String bootstrapAdminEmail;

    @Transactional(readOnly = true)
    public List<AdminUserResponse> getUsers(String actingEmail) {
        requireCurrentAdmin(actingEmail);

        return userRepository.findAll(Sort.by(Sort.Direction.ASC, "id"))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public AdminUserResponse updateRole(
            Long userId,
            Role role,
            String actingEmail
    ) {
        requireCurrentAdmin(actingEmail);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (user.getEmail().equalsIgnoreCase(actingEmail)) {
            throw new BadRequestException("You cannot change your own role.");
        }

        if (isBootstrapAdmin(user.getEmail()) && role != Role.ADMIN) {
            throw new BadRequestException("The bootstrap administrator cannot be demoted.");
        }

        user.setRole(role);
        return toResponse(userRepository.save(user));
    }

    @Transactional
    public void deleteUser(Long userId, String actingEmail) {
        User actingUser = requireCurrentAdmin(actingEmail);
        User target = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (target.getId().equals(actingUser.getId())) {
            throw new BadRequestException("You cannot delete your own account.");
        }
        if (isBootstrapAdmin(target.getEmail())) {
            throw new BadRequestException("The bootstrap administrator cannot be deleted.");
        }

        List<Long> deletedDocumentIds = pdfRepository
                .findByOwner_IdOrderByUploadedAtDesc(target.getId())
                .stream()
                .map(PdfDocument::getId)
                .toList();

        for (Long documentId : deletedDocumentIds) {
            pdfProcessingService.cancelAndCleanup(documentId);
            pdfDataRepository.deleteById(documentId);
            pdfRepository.deleteById(documentId);
        }

        chatMessageRepository.deleteByUserId(userId);
        chatSessionRepository.deleteByUserId(userId);
        userRepository.delete(target);

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        deletedDocumentIds.forEach(pdfProcessingService::completeDeletion);
                    }
                }
        );
    }

    private User requireCurrentAdmin(String email) {
        User actingUser = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new AccessDeniedException("Administrator access required."));

        if (actingUser.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("Administrator access required.");
        }
        return actingUser;
    }

    private AdminUserResponse toResponse(User user) {
        return new AdminUserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getCreatedAt(),
                isBootstrapAdmin(user.getEmail())
        );
    }

    private boolean isBootstrapAdmin(String email) {
        return bootstrapAdminEmail != null
                && !bootstrapAdminEmail.isBlank()
                && email != null
                && email.trim().equalsIgnoreCase(bootstrapAdminEmail.trim());
    }
}
