package com.docintel.backend.Config;

import com.docintel.backend.Service.CloudflareEmbeddingModel;
import com.docintel.backend.Service.GeminiEmbeddingModel;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.ai.ollama.management.ModelManagementOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import lombok.extern.slf4j.Slf4j;

@Configuration
@Slf4j
public class EmbeddingConfig {

    @Bean
    @Primary
    public EmbeddingModel embeddingModel(
            @Value("${docintel.ai.embedding-provider:OLLAMA}") String provider,
            @Value("${gemini.api-key:}") String geminiApiKey,
            @Value("${cloudflare.account-id:}") String cloudflareAccountId,
            @Value("${cloudflare.api-token:}") String cloudflareApiToken,
            @Value("${cloudflare.embedding-model:@cf/baai/bge-base-en-v1.5}")
            String cloudflareEmbeddingModel,
            @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String ollamaBaseUrl,
            @Value("${spring.ai.ollama.embedding.model:nomic-embed-text}") String ollamaEmbeddingModel
    ) {
        if ("GEMINI".equalsIgnoreCase(provider == null ? "" : provider.trim())) {
            log.info("Using hosted Gemini embeddings");
            return new GeminiEmbeddingModel(geminiApiKey);
        }

        if ("CLOUDFLARE".equalsIgnoreCase(provider == null ? "" : provider.trim())) {
            log.info("Using Cloudflare Workers AI embeddings");
            return new CloudflareEmbeddingModel(
                    cloudflareAccountId, cloudflareApiToken, cloudflareEmbeddingModel
            );
        }

        if ("OLLAMA".equalsIgnoreCase(provider == null ? "" : provider.trim())) {
            log.info("Using Ollama embeddings at {}", ollamaBaseUrl);
            return OllamaEmbeddingModel.builder()
                    .ollamaApi(OllamaApi.builder().baseUrl(ollamaBaseUrl).build())
                    .options(OllamaEmbeddingOptions.builder()
                            .model(ollamaEmbeddingModel)
                            .build())
                    .observationRegistry(ObservationRegistry.NOOP)
                    .modelManagementOptions(ModelManagementOptions.defaults())
                    .build();
        }

        throw new IllegalStateException("Unsupported AI provider for embeddings: " + provider);
    }
}
