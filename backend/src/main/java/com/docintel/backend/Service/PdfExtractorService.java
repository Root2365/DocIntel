package com.docintel.backend.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

@Service
public class PdfExtractorService {

    private static final int CHUNK_SIZE = 1100;
    private static final int OVERLAP = 125;
    private static final int MAX_BATCH_CHUNKS = 75;
    private static final int MAX_BATCH_PAGES = 20;

    public record RawChunk(
            int pageNumber,
            int chunkIndex,
            String content
    ) {
    }

    public void extractAndChunkInBatches(
            Path pdfPath,
            BooleanSupplier cancelled,
            Consumer<List<RawChunk>> batchConsumer
    ) throws IOException {
        try (PDDocument document = Loader.loadPDF(
                pdfPath.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
            PDFTextStripper stripper = new PDFTextStripper();
            List<RawChunk> batch = new ArrayList<>(MAX_BATCH_CHUNKS);
            int globalChunkIndex = 0;
            int pagesSinceFlush = 0;

            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                if (cancelled.getAsBoolean()) {
                    throw new CancellationException("PDF processing was cancelled.");
                }

                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(document);
                if (text != null && !text.isBlank()) {
                    text = text.trim();
                    int start = 0;

                    while (start < text.length()) {
                        int end = Math.min(start + CHUNK_SIZE, text.length());
                        String content = text.substring(start, end).trim();
                        if (!content.isEmpty()) {
                            batch.add(new RawChunk(page, globalChunkIndex++, content));
                        }

                        if (batch.size() >= MAX_BATCH_CHUNKS) {
                            emitBatch(batch, batchConsumer);
                            pagesSinceFlush = 0;
                        }
                        if (end >= text.length()) {
                            break;
                        }
                        start = end - OVERLAP;
                    }
                }

                pagesSinceFlush++;
                if (pagesSinceFlush >= MAX_BATCH_PAGES && !batch.isEmpty()) {
                    emitBatch(batch, batchConsumer);
                    pagesSinceFlush = 0;
                }
            }

            if (!batch.isEmpty()) {
                emitBatch(batch, batchConsumer);
            }
        }
    }

    private void emitBatch(
            List<RawChunk> batch,
            Consumer<List<RawChunk>> batchConsumer
    ) {
        batchConsumer.accept(List.copyOf(batch));
        batch.clear();
    }
}
