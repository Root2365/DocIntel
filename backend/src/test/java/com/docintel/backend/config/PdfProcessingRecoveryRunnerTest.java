package com.docintel.backend.config;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.docintel.backend.repository.PdfRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class PdfProcessingRecoveryRunnerTest {

    @Test
    void marksInterruptedProcessingJobsAsFailedAtStartup() throws Exception {
        PdfRepository pdfRepository = mock(PdfRepository.class);
        when(pdfRepository.failStaleProcessingDocuments()).thenReturn(3);

        PdfProcessingRecoveryRunner runner =
                new PdfProcessingRecoveryRunner(pdfRepository);
        runner.run(new DefaultApplicationArguments(new String[0]));

        verify(pdfRepository).failStaleProcessingDocuments();
    }
}
