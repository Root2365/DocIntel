package com.docintel.backend.config;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EmbeddingConfigTest {

    @Test
    void rejectsVectorDimensionsOtherThan768AtStartup() {
        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> new EmbeddingConfig().embeddingModel(
                        "OLLAMA",
                        1536,
                        "",
                        "",
                        "",
                        "",
                        "http://localhost:11434",
                        "nomic-embed-text",
                        300
                )
        );

        assertTrue(error.getMessage().contains("VECTOR_DIMENSIONS must be 768"));
    }

    @Test
    void requiresCloudflareCredentialsWhenCloudflareEmbeddingsAreSelected() {
        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> new EmbeddingConfig().embeddingModel(
                        "CLOUDFLARE",
                        768,
                        "",
                        "",
                        "",
                        "@cf/baai/bge-base-en-v1.5",
                        "http://localhost:11434",
                        "nomic-embed-text",
                        300
                )
        );

        assertTrue(error.getMessage().contains("CLOUDFLARE_ACCOUNT_ID"));
    }

    @Test
    void rejectsNonPositiveOllamaReadTimeout() {
        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> new EmbeddingConfig().embeddingModel(
                        "OLLAMA",
                        768,
                        "",
                        "",
                        "",
                        "",
                        "http://localhost:11434",
                        "nomic-embed-text",
                        0
                )
        );

        assertTrue(error.getMessage().contains("OLLAMA_READ_TIMEOUT_SECONDS"));
    }
}
