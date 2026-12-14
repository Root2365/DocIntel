package com.docintel.backend.service;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientResponseException;

import com.docintel.backend.common.exception.AiServiceException;

@ExtendWith(OutputCaptureExtension.class)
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

    @Test
    void rewritesGroqFollowUpWithOneFastFallbackModelCall() {
        LlmService llmService = createService("GROQ");
        doReturn("standalone query")
                .when(llmService).callProvider(
                        eq("GROQ"), eq("openai/gpt-oss-20b"), anyString(), eq(Duration.ofSeconds(5))
                );

        assertEquals("standalone query", llmService.rewriteSearchQuery("prior exchange", "and when?"));

        verify(llmService).callProvider(
                eq("GROQ"), eq("openai/gpt-oss-20b"), anyString(), eq(Duration.ofSeconds(5))
        );
        verify(llmService, never()).callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());
        verify(llmService, never()).callProvider(eq("GEMINI"), anyString(), anyString());
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403})
    void logsProviderAuthenticationFailuresBeforeFallingBack(int status, CapturedOutput output) {
        LlmService llmService = createService("GROQ");
        doAnswer(invocation -> {
                        throw providerFailure(status);
        }).when(llmService).callProvider(eq("GROQ"), eq("openai/gpt-oss-120b"), anyString());
        doAnswer(invocation -> {
                        throw providerFailure(status);
        }).when(llmService).callProvider(eq("GROQ"), eq("openai/gpt-oss-20b"), anyString());
        doReturn("Gemini answer")
                .when(llmService).callProvider(eq("GEMINI"), eq("gemini-2.5-flash"), anyString());

        assertEquals("Gemini answer", llmService.generateAnswer("context", "question"));

        String logs = output.getAll();
        int errorIndex = logs.indexOf("AI provider [GROQ] returned HTTP " + status);
        int fallbackIndex = logs.indexOf("Falling back from the primary AI provider to GEMINI");
        org.junit.jupiter.api.Assertions.assertTrue(
                errorIndex >= 0
                        && logs.contains("ERROR")
                        && fallbackIndex > errorIndex
        );
    }

    private RuntimeException providerFailure(int status) {
        if (status == 401) {
            return HttpClientErrorException.create(
                    HttpStatus.UNAUTHORIZED, "Provider error", HttpHeaders.EMPTY,
                    new byte[0], java.nio.charset.StandardCharsets.UTF_8
            );
        }
        RestClientResponseException response = new RestClientResponseException(
                "Provider error",
                HttpStatus.FORBIDDEN,
                "Forbidden",
                HttpHeaders.EMPTY,
                new byte[0],
                java.nio.charset.StandardCharsets.UTF_8
        );
        return new RuntimeException("wrapped provider response", response);
    }

    private LlmService createService(String provider) {
        LlmService service = spy(new LlmService(mock(OllamaChatModel.class)));
        ReflectionTestUtils.setField(service, "provider", provider);
        ReflectionTestUtils.setField(service, "groqApiKey", "test-groq-key");
        ReflectionTestUtils.setField(service, "geminiApiKey", "test-gemini-key");
        ReflectionTestUtils.setField(service, "groqModel", "openai/gpt-oss-120b");
        ReflectionTestUtils.setField(service, "groqFallbackModel", "openai/gpt-oss-20b");
        ReflectionTestUtils.setField(service, "groqBaseUrl", "https://api.groq.com/openai/v1");
        ReflectionTestUtils.setField(service, "geminiBaseUrl", "https://generativelanguage.googleapis.com/v1beta/openai");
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
