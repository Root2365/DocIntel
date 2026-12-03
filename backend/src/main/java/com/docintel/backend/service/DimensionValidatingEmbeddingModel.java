package com.docintel.backend.service;

import com.docintel.backend.common.exception.AiServiceException;
import java.util.List;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.web.client.ResourceAccessException;

@Slf4j
public class DimensionValidatingEmbeddingModel extends AbstractEmbeddingModel {

    private static final int REQUIRED_DIMENSIONS = 768;

    private final EmbeddingModel delegate;

    public DimensionValidatingEmbeddingModel(EmbeddingModel delegate) {
        this.delegate = delegate;
        this.embeddingDimensions.set(REQUIRED_DIMENSIONS);
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        EmbeddingResponse response = executeWithRetry(() -> delegate.call(request));
        if (response == null || response.getResults() == null) {
            throw new AiServiceException("Embedding provider returned an empty response.");
        }
        response.getResults().forEach(embedding -> validate(embedding.getOutput()));
        return response;
    }

    @Override
    public float[] embed(Document document) {
        return validate(executeWithRetry(() -> delegate.embed(document)));
    }

    @Override
    public float[] embed(String text) {
        return embed(List.of(text)).get(0);
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        return call(new EmbeddingRequest(texts, null)).getResults().stream()
                .map(Embedding::getOutput)
                .map(this::validate)
                .toList();
    }

    private float[] validate(float[] embedding) {
        if (embedding == null || embedding.length != REQUIRED_DIMENSIONS) {
            int actualDimensions = embedding == null ? 0 : embedding.length;
            throw new AiServiceException(
                    "Embedding provider returned " + actualDimensions
                            + " dimensions; vector_store requires exactly 768."
            );
        }
        return embedding;
    }

    private <T> T executeWithRetry(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (ResourceAccessException firstFailure) {
            log.warn("Embedding provider connection failed; retrying the request once.");
            try {
                return operation.get();
            } catch (ResourceAccessException retryFailure) {
                if (retryFailure != firstFailure) {
                    retryFailure.addSuppressed(firstFailure);
                }
                throw retryFailure;
            }
        }
    }
}
