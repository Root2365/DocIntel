package com.docintel.backend.service;

import com.docintel.backend.entity.DocumentChunk;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.repository.DocumentChunkRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DocumentChunkPersistenceService {

    private final DocumentChunkRepository chunkRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public List<DocumentChunk> saveChunks(
            Long documentId,
            List<PdfExtractorService.RawChunk> rawChunks
    ) {
        PdfDocument documentReference = entityManager.getReference(PdfDocument.class, documentId);
        List<DocumentChunk> chunks = new ArrayList<>(rawChunks.size());
        for (PdfExtractorService.RawChunk rawChunk : rawChunks) {
            chunks.add(DocumentChunk.builder()
                    .document(documentReference)
                    .pageNumber(rawChunk.pageNumber())
                    .chunkIndex(rawChunk.chunkIndex())
                    .content(rawChunk.content())
                    .build());
        }
        return chunkRepository.saveAllAndFlush(chunks);
    }
}
