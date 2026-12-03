package com.docintel.backend;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import com.docintel.backend.service.PdfService;
import com.docintel.backend.service.PdfProcessingService;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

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
