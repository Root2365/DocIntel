package com.docintel.backend.service;

import com.docintel.backend.entity.DocumentChunk;
import com.docintel.backend.entity.PdfData;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.entity.DocumentStatus;
import com.docintel.backend.repository.DocumentChunkRepository;
import com.docintel.backend.repository.PdfDataRepository;
import com.docintel.backend.repository.PdfRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class PdfProcessingService {

    private final PdfRepository pdfRepository;
    private final PdfDataRepository pdfDataRepository;
    private final DocumentChunkRepository chunkRepository;
    private final PdfExtractorService pdfExtractorService;
    private final VectorStore vectorStore;
    private final Executor taskExecutor;
    private final ConcurrentHashMap<Long, JobControl> activeJobs = new ConcurrentHashMap<>();

    public PdfProcessingService(
            PdfRepository pdfRepository,
            PdfDataRepository pdfDataRepository,
            DocumentChunkRepository chunkRepository,
            PdfExtractorService pdfExtractorService,
            VectorStore vectorStore,
            @Qualifier("taskExecutor") Executor taskExecutor
    ) {
        this.pdfRepository = pdfRepository;
        this.pdfDataRepository = pdfDataRepository;
        this.chunkRepository = chunkRepository;
        this.pdfExtractorService = pdfExtractorService;
        this.vectorStore = vectorStore;
        this.taskExecutor = taskExecutor;
    }

    public void processPdfAsync(Long documentId) {
        JobControl job = new JobControl();
        JobControl existing = activeJobs.putIfAbsent(documentId, job);
        if (existing != null) {
            if (!existing.cancelled.get()) {
                log.warn("Skipping duplicate PDF processing job for document {}", documentId);
            }
            return;
        }

        try {
            taskExecutor.execute(() -> processPdf(documentId, job));
        } catch (RejectedExecutionException ex) {
            activeJobs.remove(documentId, job);
            log.error("Could not schedule PDF processing for document {}", documentId, ex);
            pdfRepository.updateStatusById(documentId, DocumentStatus.FAILED);
            throw ex;
        }
    }

    public void cancelAndCleanup(Long documentId) {
        JobControl job = activeJobs.computeIfAbsent(documentId, ignored -> new JobControl());
        job.cancelled.set(true);
        job.lock.lock();
        try {
            cleanupPartialIndex(documentId);
            job.cleanupComplete.set(true);
        } finally {
            job.lock.unlock();
        }
    }

    public void completeDeletion(Long documentId) {
        activeJobs.remove(documentId);
    }

    private void processPdf(Long documentId, JobControl job) {
        Path temporaryPdf = null;

        try {
            AtomicInteger processedChunks = new AtomicInteger();
            job.lock.lock();
            try {
                if (job.cancelled.get() || !pdfRepository.existsById(documentId)
                        || pdfRepository.updateStatusById(documentId, DocumentStatus.PROCESSING) == 0) {
                    job.cancelled.set(true);
                    return;
                }
            } finally {
                job.lock.unlock();
            }

            PdfDocument document = pdfRepository.findById(documentId).orElse(null);
            if (document == null || job.cancelled.get()) {
                job.cancelled.set(true);
                return;
            }
            String fileName = document.getFileName();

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

            pdfExtractorService.extractAndChunkInBatches(
                    temporaryPdf,
                    job.cancelled::get,
                    rawChunks -> {
                        processBatch(documentId, fileName, rawChunks, job);
                        processedChunks.addAndGet(rawChunks.size());
                    }
            );

            job.lock.lock();
            try {
                if (job.cancelled.get() || !pdfRepository.existsById(documentId)) {
                    job.cancelled.set(true);
                    return;
                }
                if (pdfRepository.updateStatusById(documentId, DocumentStatus.READY) == 0) {
                    job.cancelled.set(true);
                    return;
                }
            } finally {
                job.lock.unlock();
            }

            log.info(
                    "Successfully processed document {} with {} chunks",
                    documentId,
                    processedChunks.get()
            );
        } catch (CancellationException ex) {
            job.cancelled.set(true);
            cleanupAfterFailure(documentId, ex);
            log.info("Stopped PDF processing for cancelled document {}", documentId);
        } catch (Throwable ex) {
            boolean cancelled = job.cancelled.get();
            job.cancelled.set(true);
            log.error("Failed processing document {}", documentId, ex);
            cleanupAfterFailure(documentId, ex);
            if (!cancelled) {
                try {
                    pdfRepository.updateStatusById(documentId, DocumentStatus.FAILED);
                } catch (Throwable statusFailure) {
                    ex.addSuppressed(statusFailure);
                    log.error("Could not mark document {} as failed", documentId, statusFailure);
                }
            }
            rethrowIfFatal(ex);
        } finally {
            if (temporaryPdf != null) {
                try {
                    Files.deleteIfExists(temporaryPdf);
                } catch (IOException ex) {
                    log.error("Could not delete temporary PDF file {}", temporaryPdf, ex);
                }
            }
            activeJobs.remove(documentId, job);
        }
    }

    private void processBatch(
            Long documentId,
            String fileName,
            List<PdfExtractorService.RawChunk> rawChunks,
            JobControl job
    ) {
        job.lock.lock();
        try {
            if (job.cancelled.get() || !pdfRepository.existsById(documentId)) {
                job.cancelled.set(true);
                throw new CancellationException("PDF processing was cancelled.");
            }

            List<DocumentChunk> chunks = new ArrayList<>(rawChunks.size());
            PdfDocument documentReference = pdfRepository.getReferenceById(documentId);
            for (PdfExtractorService.RawChunk rawChunk : rawChunks) {
                chunks.add(DocumentChunk.builder()
                        .document(documentReference)
                        .pageNumber(rawChunk.pageNumber())
                        .chunkIndex(rawChunk.chunkIndex())
                        .content(rawChunk.content())
                        .build());
            }

            List<DocumentChunk> savedChunks = chunkRepository.saveAllAndFlush(chunks);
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
            chunks.clear();
            savedChunks.clear();
            vectorDocuments.clear();
        } finally {
            job.lock.unlock();
        }
    }

    private void cleanupAfterFailure(Long documentId, Throwable failure) {
        JobControl job = activeJobs.get(documentId);
        if (job == null) {
            return;
        }
        job.lock.lock();
        try {
            if (job.cleanupComplete.get()) {
                return;
            }
            cleanupPartialIndex(documentId);
            job.cleanupComplete.set(true);
        } catch (Throwable cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
            log.error("Could not clean partial index for document {}", documentId, cleanupFailure);
        } finally {
            job.lock.unlock();
        }
    }

    private void cleanupPartialIndex(Long documentId) {
        List<String> vectorIds = chunkRepository
                .findByDocument_IdOrderByChunkIndexAsc(documentId)
                .stream()
                .map(chunk -> VectorStoreDocumentId.fromChunkId(chunk.getId()))
                .toList();

        if (!vectorIds.isEmpty()) {
            vectorStore.delete(vectorIds);
        }
        chunkRepository.deleteByDocument_Id(documentId);
    }

    private void rethrowIfFatal(Throwable failure) {
        if (failure instanceof VirtualMachineError error) {
            throw error;
        }
        if (failure instanceof ThreadDeath error) {
            throw error;
        }
        if (failure instanceof LinkageError error) {
            throw error;
        }
    }

    private static final class JobControl {
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final AtomicBoolean cleanupComplete = new AtomicBoolean();
        private final ReentrantLock lock = new ReentrantLock();
    }
}
