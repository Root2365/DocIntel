package com.docintel.backend.config;

import com.docintel.backend.service.CloudflareEmbeddingModel;
import com.docintel.backend.service.DimensionValidatingEmbeddingModel;
import com.docintel.backend.service.GeminiEmbeddingModel;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.ai.ollama.management.ModelManagementOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.RestClient;
import lombok.extern.slf4j.Slf4j;

@Configuration
@Slf4j
public class EmbeddingConfig {

    @Bean
    @Primary
    public EmbeddingModel embeddingModel(
            @Value("${docintel.ai.embedding-provider:OLLAMA}") String provider,
            @Value("${spring.ai.vectorstore.pgvector.dimensions:768}") int vectorDimensions,
            @Value("${gemini.api-key:}") String geminiApiKey,
            @Value("${cloudflare.account-id:}") String cloudflareAccountId,
            @Value("${cloudflare.api-token:}") String cloudflareApiToken,
            @Value("${cloudflare.embedding-model:@cf/baai/bge-base-en-v1.5}")
            String cloudflareEmbeddingModel,
            @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String ollamaBaseUrl,
            @Value("${spring.ai.ollama.embedding.model:nomic-embed-text}") String ollamaEmbeddingModel,
            @Value("${docintel.ai.ollama.read-timeout-seconds:300}") int ollamaReadTimeoutSeconds
    ) {
        if (vectorDimensions != 768) {
            throw new IllegalStateException(
                    "VECTOR_DIMENSIONS must be 768 to match the DocIntel vector_store."
            );
        }

        String selectedProvider = provider == null ? "" : provider.trim();
        if ("GEMINI".equalsIgnoreCase(selectedProvider)) {
            requireConfigured(geminiApiKey, "GEMINI_API_KEY");
            log.info("Using hosted Gemini embeddings");
            return validateDimensions(new GeminiEmbeddingModel(geminiApiKey));
        }

        if ("CLOUDFLARE".equalsIgnoreCase(selectedProvider)) {
            requireConfigured(cloudflareAccountId, "CLOUDFLARE_ACCOUNT_ID");
            requireConfigured(cloudflareApiToken, "CLOUDFLARE_API_TOKEN");
            requireConfigured(cloudflareEmbeddingModel, "CLOUDFLARE_EMBEDDING_MODEL");
            log.info("Using Cloudflare Workers AI embeddings");
            return validateDimensions(new CloudflareEmbeddingModel(
                    cloudflareAccountId, cloudflareApiToken, cloudflareEmbeddingModel
            ));
        }

        if ("OLLAMA".equalsIgnoreCase(selectedProvider)) {
            requireConfigured(ollamaBaseUrl, "OLLAMA_BASE_URL");
            requireConfigured(ollamaEmbeddingModel, "OLLAMA_EMBEDDING_MODEL");
            if (ollamaReadTimeoutSeconds <= 0) {
                throw new IllegalStateException("OLLAMA_READ_TIMEOUT_SECONDS must be greater than zero.");
            }
            log.info("Using Ollama embeddings at {}", ollamaBaseUrl);
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
            );
            requestFactory.setReadTimeout(Duration.ofSeconds(ollamaReadTimeoutSeconds));
            return validateDimensions(OllamaEmbeddingModel.builder()
                    .ollamaApi(OllamaApi.builder()
                            .baseUrl(ollamaBaseUrl)
                            .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                            .build())
                    .options(OllamaEmbeddingOptions.builder()
                            .model(ollamaEmbeddingModel)
                            .build())
                    .observationRegistry(ObservationRegistry.NOOP)
                    .modelManagementOptions(ModelManagementOptions.defaults())
                    .build());
        }

        throw new IllegalStateException(
                "Unsupported AI provider for embeddings: " + selectedProvider
                        + ". Set EMBEDDING_PROVIDER to OLLAMA, GEMINI, or CLOUDFLARE."
        );
    }

    private void requireConfigured(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(propertyName + " must be configured for this provider.");
        }
    }

    private EmbeddingModel validateDimensions(EmbeddingModel model) {
        return new DimensionValidatingEmbeddingModel(model);
    }
}
