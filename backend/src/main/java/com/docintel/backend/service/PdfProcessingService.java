package com.docintel.backend.service;

import com.docintel.backend.entity.DocumentChunk;
import com.docintel.backend.entity.DocumentStatus;
import com.docintel.backend.entity.PdfData;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.repository.DocumentChunkRepository;
import com.docintel.backend.repository.PdfDataRepository;
import com.docintel.backend.repository.PdfRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class PdfProcessingService {

    private final PdfRepository pdfRepository;
    private final PdfDataRepository pdfDataRepository;
    private final DocumentChunkRepository chunkRepository;
    private final DocumentChunkPersistenceService chunkPersistenceService;
    private final PdfExtractorService pdfExtractorService;
    private final VectorStore vectorStore;
    private final Executor taskExecutor;

    public PdfProcessingService(
            PdfRepository pdfRepository,
            PdfDataRepository pdfDataRepository,
            DocumentChunkRepository chunkRepository,
            DocumentChunkPersistenceService chunkPersistenceService,
            PdfExtractorService pdfExtractorService,
            VectorStore vectorStore,
            @Qualifier("taskExecutor") Executor taskExecutor
    ) {
        this.pdfRepository = pdfRepository;
        this.pdfDataRepository = pdfDataRepository;
        this.chunkRepository = chunkRepository;
        this.chunkPersistenceService = chunkPersistenceService;
        this.pdfExtractorService = pdfExtractorService;
        this.vectorStore = vectorStore;
        this.taskExecutor = taskExecutor;
    }

    public void processPdfAsync(Long documentId) {
        try {
            taskExecutor.execute(() -> processPdf(documentId));
        } catch (RejectedExecutionException ex) {
            log.error("Could not schedule PDF processing for document {}", documentId, ex);
            pdfRepository.updateStatusById(documentId, DocumentStatus.FAILED);
            throw ex;
        }
    }

    public void cancelAndCleanup(Long documentId) {
        cleanupPartialIndex(documentId);
    }

    public void completeDeletion(Long documentId) {
        cleanupPartialIndex(documentId);
    }

    public void cleanupPartialIndex(Long documentId) {
        vectorStore.delete(
                new FilterExpressionBuilder().eq("documentId", documentId).build()
        );
        List<String> vectorIds = chunkRepository
                .findChunkIdsByDocumentIdOrderByChunkIndexAsc(documentId)
                .stream()
                .map(VectorStoreDocumentId::fromChunkId)
                .toList();
        if (!vectorIds.isEmpty()) {
            vectorStore.delete(vectorIds);
        }
        chunkRepository.deleteByDocument_Id(documentId);
    }

    private void processPdf(Long documentId) {
        Path temporaryPdf = null;
        boolean claimed = false;
        try {
            claimed = pdfRepository.claimPendingDocument(documentId) == 1;
            if (!claimed) {
                log.debug("Skipping PDF processing because document {} is not pending", documentId);
                return;
            }

            PdfDocument document = pdfRepository.findById(documentId).orElse(null);
            if (document == null) {
                cleanupPartialIndex(documentId);
                return;
            }

            temporaryPdf = Files.createTempFile("docintel-pdf-", ".pdf");
            PdfData pdfData = pdfDataRepository.findById(documentId)
                    .orElseThrow(() -> new IllegalStateException(
                            "PDF data not found for document: " + documentId
                    ));
            byte[] pdfBytes = pdfData.getData();
            Files.write(temporaryPdf, pdfBytes);
            pdfData.setData(null);
            pdfBytes = null;
            pdfData = null;
            String fileName = document.getFileName();

            pdfExtractorService.extractAndChunkInBatches(
                    temporaryPdf,
                    () -> !pdfRepository.existsById(documentId),
                    rawChunks -> processBatch(documentId, fileName, rawChunks)
            );

            if (!pdfRepository.existsById(documentId)
                    || pdfRepository.updateStatusById(documentId, DocumentStatus.READY) != 1) {
                cleanupPartialIndex(documentId);
                return;
            }
            log.info("Successfully processed document {}", documentId);
        } catch (Exception ex) {
            log.error("Failed processing document {}", documentId, ex);
            try {
                cleanupPartialIndex(documentId);
            } catch (Exception cleanupFailure) {
                ex.addSuppressed(cleanupFailure);
                log.error("Could not clean partial index for document {}", documentId, cleanupFailure);
            }
            if (claimed && pdfRepository.existsById(documentId)) {
                try {
                    pdfRepository.updateStatusById(documentId, DocumentStatus.FAILED);
                } catch (Exception statusFailure) {
                    ex.addSuppressed(statusFailure);
                    log.error("Could not mark document {} as failed", documentId, statusFailure);
                }
            }
        } finally {
            if (temporaryPdf != null) {
                try {
                    Files.deleteIfExists(temporaryPdf);
                } catch (IOException ex) {
                    log.error("Could not delete temporary PDF file {}", temporaryPdf, ex);
                }
            }
        }
    }

    private void processBatch(
            Long documentId,
            String fileName,
            List<PdfExtractorService.RawChunk> rawChunks
    ) {
        if (!pdfRepository.existsById(documentId)) {
            throw new IllegalStateException("PDF document was deleted during processing.");
        }

        List<DocumentChunk> savedChunks = new ArrayList<>(
                chunkPersistenceService.saveChunks(documentId, rawChunks)
        );
        List<Document> vectorDocuments = savedChunks.stream()
                .map(chunk -> Document.builder()
                        .id(VectorStoreDocumentId.fromChunkId(chunk.getId()))
                        .text(chunk.getContent())
                        .metadata(Map.of(
                                "documentId", documentId,
                                "fileName", fileName,
                                "pageNumber", chunk.getPageNumber()
                        ))
                        .build())
                .collect(Collectors.toCollection(ArrayList::new));

        if (!vectorDocuments.isEmpty()) {
            vectorStore.add(List.copyOf(vectorDocuments));
        }
    }
}
