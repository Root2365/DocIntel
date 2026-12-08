package com.docintel.backend.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;

import com.docintel.backend.entity.DocumentChunk;
import com.docintel.backend.entity.DocumentStatus;
import com.docintel.backend.entity.PdfData;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.repository.DocumentChunkRepository;
import com.docintel.backend.repository.PdfDataRepository;
import com.docintel.backend.repository.PdfRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

class PdfProcessingServiceTest {

    @Test
    void doesNotProcessUnlessAtomicPendingClaimSucceeds() throws Exception {
        PdfRepository pdfRepository = mock(PdfRepository.class);
        PdfDataRepository pdfDataRepository = mock(PdfDataRepository.class);
        DocumentChunkRepository chunkRepository = mock(DocumentChunkRepository.class);
        DocumentChunkPersistenceService chunkPersistenceService =
                mock(DocumentChunkPersistenceService.class);
        PdfExtractorService extractor = mock(PdfExtractorService.class);
        VectorStore vectorStore = mock(VectorStore.class);
        when(pdfRepository.claimPendingDocument(16L)).thenReturn(0);

        PdfProcessingService processingService = new PdfProcessingService(
                pdfRepository,
                pdfDataRepository,
                chunkRepository,
                chunkPersistenceService,
                extractor,
                vectorStore,
                Runnable::run
        );

        processingService.processPdfAsync(16L);

        verify(pdfRepository).claimPendingDocument(16L);
        verify(pdfDataRepository, never()).findById(16L);
        verify(extractor, never()).extractAndChunkInBatches(
                any(Path.class), any(BooleanSupplier.class), any(Consumer.class)
        );
        verify(pdfRepository, never()).updateStatusById(16L, DocumentStatus.PROCESSING);
    }

    @Test
    void atomicallyClaimsAndIndexesPdfIncrementallyInBoundedVectorBatches() throws Exception {
        PdfRepository pdfRepository = mock(PdfRepository.class);
        PdfDataRepository pdfDataRepository = mock(PdfDataRepository.class);
        DocumentChunkRepository chunkRepository = mock(DocumentChunkRepository.class);
        DocumentChunkPersistenceService chunkPersistenceService =
                mock(DocumentChunkPersistenceService.class);
        VectorStore vectorStore = mock(VectorStore.class);
        PdfDocument pdf = PdfDocument.builder().id(17L).fileName("large.pdf").build();
        byte[] pdfBytes = PdfExtractorServiceTest.createPdf(
                20, "large document text ".repeat(250)
        );
        when(pdfRepository.claimPendingDocument(17L)).thenReturn(1);
        when(pdfRepository.existsById(17L)).thenReturn(true);
        when(pdfRepository.findById(17L)).thenReturn(Optional.of(pdf));
        when(pdfRepository.updateStatusById(eq(17L), any())).thenReturn(1);
        when(pdfDataRepository.findById(17L))
                .thenReturn(Optional.of(new PdfData(17L, pdfBytes)));

        stubChunkPersistence(chunkPersistenceService, chunkRepository, 17L);

        PdfProcessingService processingService = new PdfProcessingService(
                pdfRepository,
                pdfDataRepository,
                chunkRepository,
                chunkPersistenceService,
                new PdfExtractorService(),
                vectorStore,
                Runnable::run
        );

        processingService.processPdfAsync(17L);

        var batches = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(vectorStore, org.mockito.Mockito.atLeast(2)).add(batches.capture());
        assertTrue(batches.getAllValues().stream().allMatch(batch -> batch.size() <= 75));
        assertTrue(batches.getAllValues().stream().mapToInt(List::size).sum() > 75);
        verify(pdfRepository).claimPendingDocument(17L);
        verify(pdfRepository).updateStatusById(17L, DocumentStatus.READY);
        verify(chunkPersistenceService, org.mockito.Mockito.atLeastOnce())
                .saveChunks(eq(17L), anyList());
    }

    @Test
    void failedJobCleansPartialChunksAndVectorsAndUpdatesStatusById() throws Exception {
        PdfRepository pdfRepository = mock(PdfRepository.class);
        PdfDataRepository pdfDataRepository = mock(PdfDataRepository.class);
        DocumentChunkRepository chunkRepository = mock(DocumentChunkRepository.class);
        DocumentChunkPersistenceService chunkPersistenceService =
                mock(DocumentChunkPersistenceService.class);
        PdfExtractorService extractor = mock(PdfExtractorService.class);
        VectorStore vectorStore = mock(VectorStore.class);
        when(pdfRepository.claimPendingDocument(18L)).thenReturn(1);
        when(pdfRepository.existsById(18L)).thenReturn(true);
        when(pdfRepository.findById(18L)).thenReturn(Optional.of(
                PdfDocument.builder().id(18L).fileName("failure.pdf").build()
        ));
        when(pdfDataRepository.findById(18L))
                .thenReturn(Optional.of(new PdfData(18L, new byte[] {1, 2, 3})));
        when(chunkRepository.findChunkIdsByDocumentIdOrderByChunkIndexAsc(18L))
                .thenReturn(List.of());
        doAnswer(invocation -> {
            throw new IllegalStateException("extraction failure");
        }).when(extractor).extractAndChunkInBatches(
                any(Path.class), any(BooleanSupplier.class), any(Consumer.class)
        );

        PdfProcessingService processingService = new PdfProcessingService(
                pdfRepository,
                pdfDataRepository,
                chunkRepository,
                chunkPersistenceService,
                extractor,
                vectorStore,
                Runnable::run
        );

        processingService.processPdfAsync(18L);

        verify(vectorStore).delete(any(Filter.Expression.class));
        verify(chunkRepository).deleteByDocument_Id(18L);
        verify(pdfRepository).updateStatusById(18L, DocumentStatus.FAILED);
    }

    @Test
    void deletedDocumentDuringBatchIsCleanedWithoutBeingMarkedFailed() throws Exception {
        PdfRepository pdfRepository = mock(PdfRepository.class);
        PdfDataRepository pdfDataRepository = mock(PdfDataRepository.class);
        DocumentChunkRepository chunkRepository = mock(DocumentChunkRepository.class);
        DocumentChunkPersistenceService chunkPersistenceService =
                mock(DocumentChunkPersistenceService.class);
        PdfExtractorService extractor = mock(PdfExtractorService.class);
        VectorStore vectorStore = mock(VectorStore.class);
        when(pdfRepository.claimPendingDocument(19L)).thenReturn(1);
        when(pdfRepository.existsById(19L)).thenReturn(false);
        when(pdfRepository.findById(19L)).thenReturn(Optional.of(
                PdfDocument.builder().id(19L).fileName("deleted.pdf").build()
        ));
        when(pdfDataRepository.findById(19L))
                .thenReturn(Optional.of(new PdfData(19L, new byte[] {1, 2, 3})));
        when(chunkRepository.findChunkIdsByDocumentIdOrderByChunkIndexAsc(19L))
                .thenReturn(List.of());
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Consumer<List<PdfExtractorService.RawChunk>> batch = invocation.getArgument(2);
            batch.accept(List.of(new PdfExtractorService.RawChunk(1, 0, "orphan chunk")));
            return null;
        }).when(extractor).extractAndChunkInBatches(
                any(Path.class), any(BooleanSupplier.class), any(Consumer.class)
        );

        PdfProcessingService processingService = new PdfProcessingService(
                pdfRepository,
                pdfDataRepository,
                chunkRepository,
                chunkPersistenceService,
                extractor,
                vectorStore,
                Runnable::run
        );

        processingService.processPdfAsync(19L);

        verify(chunkPersistenceService, never()).saveChunks(eq(19L), anyList());
        verify(vectorStore).delete(any(Filter.Expression.class));
        verify(chunkRepository).deleteByDocument_Id(19L);
        verify(pdfRepository, never()).updateStatusById(19L, DocumentStatus.FAILED);
        verify(pdfRepository, never()).updateStatusById(19L, DocumentStatus.READY);
    }

    private static void stubChunkPersistence(
            DocumentChunkPersistenceService persistenceService,
            DocumentChunkRepository chunkRepository,
            Long documentId
    ) {
        AtomicLong chunkIds = new AtomicLong();
        doAnswer(invocation -> {
            List<PdfExtractorService.RawChunk> rawChunks = invocation.getArgument(1);
            List<DocumentChunk> chunks = rawChunks.stream()
                    .map(rawChunk -> DocumentChunk.builder()
                            .id(chunkIds.incrementAndGet())
                            .pageNumber(rawChunk.pageNumber())
                            .chunkIndex(rawChunk.chunkIndex())
                            .content(rawChunk.content())
                            .build())
                    .toList();
            when(chunkRepository.findChunkIdsByDocumentIdOrderByChunkIndexAsc(documentId))
                    .thenReturn(chunks.stream().map(DocumentChunk::getId).toList());
            return chunks;
        }).when(persistenceService).saveChunks(eq(documentId), anyList());
    }
}
