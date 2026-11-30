package com.docintel.backend.Service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.docintel.backend.Common.Exception.AiServiceException;

import static org.junit.jupiter.api.Assertions.assertThrows;

class LlmServiceTest {

    @Test
    void reportsMissingGeminiApiKeyInsteadOfFallingBackToOllama() {
        LlmService llmService = new LlmService();
        ReflectionTestUtils.setField(llmService, "provider", "GEMINI");
        ReflectionTestUtils.setField(llmService, "geminiApiKey", "");

        assertThrows(
                AiServiceException.class,
                () -> llmService.generateAnswer("document context", "question")
        );
    }
}
