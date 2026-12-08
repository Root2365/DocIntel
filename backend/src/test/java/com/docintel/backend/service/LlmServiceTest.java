package com.docintel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpServerErrorException;
import com.docintel.backend.common.exception.AiServiceException;

class LlmServiceTest {

    @Test
    void reportsMissingGeminiApiKeyInsteadOfFallingBackToOllama() {
        LlmService llmService = createService("GEMINI");
        ReflectionTestUtils.setField(llmService, "geminiApiKey", "");

        assertThrows(
                AiServiceException.class,
                () -> llmService.generateAnswer("document context", "question")
        );
    }

    @Test
    void fallsBackFromPrimaryGroqModelToTheConfiguredGroqModel() {
        LlmService llmService = createService("GROQ");
        makeGroqUnavailable(llmService, "openai/gpt-oss-120b");
        doReturn("answer from fallback model")
                .when(llmService).callProvider(eq("GROQ"), eq("openai/gpt-oss-20b"), anyString());

        assertEquals(
                "answer from fallback model",
                llmService.generateAnswer("context", "question")
        );
        verify(llmService, times(2))
                .callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());
        verify(llmService)
                .callProvider(eq("GROQ"), eq("openai/gpt-oss-20b"), anyString());
    }

    @Test
    void fallsBackAcrossProvidersAfterBothGroqModelsExhaustTheirRetries() {
        LlmService llmService = createService("GROQ");
        makeGroqUnavailable(llmService, "openai/gpt-oss-120b");
        makeGroqUnavailable(llmService, "openai/gpt-oss-20b");
        doReturn("answer from Gemini")
                .when(llmService).callProvider(eq("GEMINI"), eq("gemini-2.5-flash"), anyString());

        assertEquals(
                "answer from Gemini",
                llmService.generateAnswer("context", "question")
        );
        verify(llmService, times(2))
                .callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());
        verify(llmService, times(2))
                .callProvider(eq("GROQ"), eq("openai/gpt-oss-20b"), anyString());
        verify(llmService)
                .callProvider(eq("GEMINI"), eq("gemini-2.5-flash"), anyString());
    }

    @Test
    void usesGroqAsGeminisCrossProviderFallback() {
        LlmService llmService = createService("GEMINI");
        doAnswer(invocation -> {
            throw serviceUnavailable();
        }).when(llmService).callProvider(eq("GEMINI"), eq("gemini-2.5-flash"), anyString());
        doReturn("answer from Groq")
                .when(llmService).callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());

        assertEquals(
                "answer from Groq",
                llmService.generateAnswer("context", "question")
        );
        verify(llmService, times(2))
                .callProvider(eq("GEMINI"), eq("gemini-2.5-flash"), anyString());
        verify(llmService)
                .callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());
    }

    @Test
    void fallsBackToGeminiAfterGroqModelNotFoundResponses() {
        LlmService llmService = createService("GROQ");
        doAnswer(invocation -> {
            throw notFound();
        }).when(llmService).callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());
        doAnswer(invocation -> {
            throw notFound();
        }).when(llmService).callProvider(eq("GROQ"), eq("openai/gpt-oss-20b"), anyString());
        doReturn("answer from Gemini")
                .when(llmService).callProvider(eq("GEMINI"), eq("gemini-2.5-flash"), anyString());

        assertEquals(
                "answer from Gemini",
                llmService.generateAnswer("context", "question")
        );
        verify(llmService)
                .callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());
        verify(llmService)
                .callProvider(eq("GROQ"), eq("openai/gpt-oss-20b"), anyString());
        verify(llmService)
                .callProvider(eq("GEMINI"), eq("gemini-2.5-flash"), anyString());
    }

    @Test
    void retriesOnceOnRateLimitBeforeUsingTheGroqModelFallback() {
        LlmService llmService = createService("GROQ");
        doAnswer(invocation -> {
            throw rateLimited();
        }).when(llmService).callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());
        doReturn("answer after rate limit")
                .when(llmService).callProvider(eq("GROQ"), eq("openai/gpt-oss-20b"), anyString());

        assertEquals(
                "answer after rate limit",
                llmService.generateAnswer("context", "question")
        );
        verify(llmService, times(2))
                .callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());
    }

    @Test
    void rejectsMissingPrimaryProviderKeyDuringStartupValidation() {
        LlmService llmService = createService("GROQ");
        ReflectionTestUtils.setField(llmService, "groqApiKey", "");

        assertThrows(IllegalStateException.class, llmService::validateConfiguration);
    }

    private LlmService createService(String provider) {
        LlmService service = spy(new LlmService(mock(OllamaChatModel.class)));
        ReflectionTestUtils.setField(service, "provider", provider);
        ReflectionTestUtils.setField(service, "groqApiKey", "test-groq-key");
        ReflectionTestUtils.setField(service, "geminiApiKey", "test-gemini-key");
        ReflectionTestUtils.setField(service, "groqModel", "openai/gpt-oss-120b");
        ReflectionTestUtils.setField(service, "groqFallbackModel", "openai/gpt-oss-20b");
        ReflectionTestUtils.setField(service, "geminiModel", "gemini-2.5-flash");
        return service;
    }

    private void makeGroqUnavailable(LlmService service, String model) {
        doAnswer(invocation -> {
            throw serviceUnavailable();
        }).when(service).callProvider(eq("GROQ"), eq(model), anyString());
    }

    private HttpServerErrorException serviceUnavailable() {
        return new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE);
    }

    private HttpClientErrorException rateLimited() {
        return HttpClientErrorException.create(
                HttpStatus.TOO_MANY_REQUESTS,
                "Too Many Requests",
                HttpHeaders.EMPTY,
                new byte[0],
                java.nio.charset.StandardCharsets.UTF_8
        );
    }

    private HttpClientErrorException notFound() {
        return HttpClientErrorException.create(
                HttpStatus.NOT_FOUND,
                "Not Found",
                HttpHeaders.EMPTY,
                new byte[0],
                java.nio.charset.StandardCharsets.UTF_8
        );
    }
}
