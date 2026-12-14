package com.docintel.backend;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

import com.docintel.backend.entity.DocumentChunk;
import com.docintel.backend.entity.DocumentStatus;
import com.docintel.backend.entity.PdfData;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.entity.Role;
import com.docintel.backend.entity.User;
import com.docintel.backend.repository.DocumentChunkRepository;
import com.docintel.backend.repository.PdfDataRepository;
import com.docintel.backend.repository.PdfRepository;
import com.docintel.backend.repository.UserRepository;
import com.docintel.backend.service.PdfProcessingService;
import com.docintel.backend.service.PdfService;

import jakarta.persistence.EntityManager;

@SpringBootTest(properties = "JWT_SECRET=test-only-secret-with-at-least-32-bytes")
class BackendApplicationTests {

	@Autowired
	private PdfService pdfService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PdfRepository pdfRepository;

	@Autowired
	private PdfDataRepository pdfDataRepository;

	@Autowired
	private DocumentChunkRepository chunkRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private PdfProcessingService pdfProcessingService;

	private Long deletedPdfId;

	@Test
	void contextLoads() {
	}

	@Test
	@Transactional
	void expiresOnlyProcessingDocumentsOlderThanFifteenMinutesOrWithoutAStartTime() {
		String suffix = UUID.randomUUID().toString();
		User owner = userRepository.saveAndFlush(User.builder()
				.name("Processing timeout test")
				.email("processing-timeout-" + suffix + "@example.test")
				.password("not-used")
				.role(Role.USER)
				.build());
		LocalDateTime now = LocalDateTime.now();
		PdfDocument expired = saveProcessingDocument(owner, suffix + "-expired", now.minusMinutes(16));
		PdfDocument missingStart = saveProcessingDocument(owner, suffix + "-missing", null);
		PdfDocument recent = saveProcessingDocument(owner, suffix + "-recent", now.minusMinutes(14));
		PdfDocument pending = pdfRepository.saveAndFlush(PdfDocument.builder()
				.fileName("pending.pdf")
				.storagePath("database:document/" + suffix + "-pending.pdf")
				.contentType("application/pdf")
				.fileSize(5L)
				.status(DocumentStatus.PENDING)
				.owner(owner)
				.build());

		assertEquals(2, pdfRepository.failTimedOutProcessingDocuments(now.minusMinutes(15)));
		entityManager.clear();
		assertEquals(DocumentStatus.FAILED, pdfRepository.findById(expired.getId()).orElseThrow().getStatus());
		assertNull(pdfRepository.findById(expired.getId()).orElseThrow().getProcessingStartedAt());
		assertEquals(DocumentStatus.FAILED, pdfRepository.findById(missingStart.getId()).orElseThrow().getStatus());
		assertEquals(DocumentStatus.PROCESSING, pdfRepository.findById(recent.getId()).orElseThrow().getStatus());
		assertEquals(DocumentStatus.PENDING, pdfRepository.findById(pending.getId()).orElseThrow().getStatus());

		assertEquals(1, pdfRepository.claimPendingDocument(pending.getId()));
		entityManager.clear();
		assertEquals(DocumentStatus.PROCESSING, pdfRepository.findById(pending.getId()).orElseThrow().getStatus());
		assertNotNull(pdfRepository.findById(pending.getId()).orElseThrow().getProcessingStartedAt());
		pdfRepository.updateStatusById(pending.getId(), DocumentStatus.FAILED);
		assertEquals(1, pdfRepository.resetFailedDocument(pending.getId()));
		entityManager.clear();
		assertNull(pdfRepository.findById(pending.getId()).orElseThrow().getProcessingStartedAt());
	}

	private PdfDocument saveProcessingDocument(User owner, String key, LocalDateTime startedAt) {
		return pdfRepository.saveAndFlush(PdfDocument.builder()
				.fileName(key + ".pdf")
				.storagePath("database:document/" + key + ".pdf")
				.contentType("application/pdf")
				.fileSize(5L)
				.status(DocumentStatus.PROCESSING)
				.processingStartedAt(startedAt)
				.owner(owner)
				.build());
	}

	@Test
	@Transactional
	void adminCanDeleteIndexedPdfWithoutTransientChunkReferenceAtCommit() {
		String suffix = UUID.randomUUID().toString();
		User admin = userRepository.saveAndFlush(User.builder()
				.name("Deletion test admin")
				.email("delete-admin-" + suffix + "@example.test")
				.password("not-used")
				.role(Role.ADMIN)
				.build());
		PdfDocument pdf = pdfRepository.saveAndFlush(PdfDocument.builder()
				.fileName("indexed.pdf")
				.storagePath("database:document/" + suffix + ".pdf")
				.contentType("application/pdf")
				.fileSize(5L)
				.status(DocumentStatus.READY)
				.owner(admin)
				.build());
		pdfDataRepository.saveAndFlush(new PdfData(pdf.getId(), new byte[] {1, 2, 3, 4, 5}));
		DocumentChunk savedChunk = chunkRepository.saveAndFlush(DocumentChunk.builder()
				.document(pdf)
				.pageNumber(1)
				.chunkIndex(0)
				.content("indexed content")
				.build());
		deletedPdfId = pdf.getId();

		entityManager.clear();
		SecurityContextHolder.getContext().setAuthentication(
				new TestingAuthenticationToken(admin.getEmail(), "", "ROLE_ADMIN")
		);
		try {
			pdfService.delete(pdf.getId());

			assertFalse(pdfRepository.existsById(pdf.getId()));
			assertFalse(pdfDataRepository.existsById(pdf.getId()));
			assertFalse(chunkRepository.existsById(savedChunk.getId()));
			assertTrue(chunkRepository
					.findChunkIdsByDocumentIdOrderByChunkIndexAsc(pdf.getId())
					.isEmpty());
		} finally {
			SecurityContextHolder.clearContext();
		}
	}

	@AfterTransaction
	void clearCancelledJobAfterRollback() {
		if (deletedPdfId != null) {
			pdfProcessingService.completeDeletion(deletedPdfId);
		}
	}

}
