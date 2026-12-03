package com.docintel.backend.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

class PdfExtractorServiceTest {

    @Test
    void emitsBoundedBatchesWhileExtractingPdfPages() throws Exception {
        PdfExtractorService extractor = new PdfExtractorService();
        Path pdfPath = Files.createTempFile("pdf-extractor-test-", ".pdf");
        try {
            Files.write(pdfPath, createPdf(20, "large document text ".repeat(250)));
            List<List<PdfExtractorService.RawChunk>> batches = new ArrayList<>();

            extractor.extractAndChunkInBatches(pdfPath, () -> false, batches::add);

            assertTrue(batches.size() > 1);
            assertTrue(batches.stream().allMatch(batch -> batch.size() <= 75));
            assertTrue(batches.stream().mapToInt(List::size).sum() > 75);
        } finally {
            Files.deleteIfExists(pdfPath);
        }
    }

    @Test
    void stopsExtractingWhenCancellationIsRequested() throws Exception {
        PdfExtractorService extractor = new PdfExtractorService();
        Path pdfPath = Files.createTempFile("pdf-extractor-cancel-test-", ".pdf");
        try {
            Files.write(pdfPath, createPdf(20, "cancel text ".repeat(500)));
            AtomicBoolean cancelled = new AtomicBoolean();
            List<PdfExtractorService.RawChunk> emitted = new ArrayList<>();

            assertThrows(CancellationException.class, () ->
                    extractor.extractAndChunkInBatches(
                            pdfPath,
                            cancelled::get,
                            batch -> {
                                emitted.addAll(batch);
                                cancelled.set(true);
                            }
                    ));

            assertEquals(75, emitted.size());
        } finally {
            Files.deleteIfExists(pdfPath);
        }
    }

    static byte[] createPdf(int pageCount, String pageText) throws Exception {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(font, 12);
                    content.newLineAtOffset(25, 700);
                    content.showText(pageText);
                    content.endText();
                }
            }
            document.save(output);
            return output.toByteArray();
        }
    }
}
