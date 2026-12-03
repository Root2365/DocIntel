package com.docintel.backend.config;

import com.docintel.backend.repository.PdfRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class PdfProcessingRecoveryRunner implements ApplicationRunner {

    private final PdfRepository pdfRepository;

    @Override
    public void run(ApplicationArguments args) {
        int recoveredCount = pdfRepository.failStaleProcessingDocuments();
        if (recoveredCount > 0) {
            log.warn("Marked {} interrupted PDF processing jobs as FAILED", recoveredCount);
        }
    }
}
