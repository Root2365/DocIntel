package com.docintel.backend.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.docintel.backend.common.exception.AiServiceException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.web.client.ResourceAccessException;

class DimensionValidatingEmbeddingModelTest {

    @Test
    void rejectsRuntimeEmbeddingDimensionsThatDoNotMatchVectorStore() {
        EmbeddingModel delegate = mock(EmbeddingModel.class);
        when(delegate.call(any(EmbeddingRequest.class)))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(new float[384], 0))));

        DimensionValidatingEmbeddingModel model =
                new DimensionValidatingEmbeddingModel(delegate);

        assertThrows(AiServiceException.class, () -> model.embed("sample text"));
    }

    @Test
    void retriesAnEmbeddingRequestOnceAfterConnectionFailure() {
        EmbeddingModel delegate = mock(EmbeddingModel.class);
        when(delegate.call(any(EmbeddingRequest.class)))
                .thenThrow(new ResourceAccessException("read timeout"))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(new float[768], 0))));

        DimensionValidatingEmbeddingModel model =
                new DimensionValidatingEmbeddingModel(delegate);

        model.embed("sample text");

        verify(delegate, times(2)).call(any(EmbeddingRequest.class));
    }

    @Test
    void propagatesConnectionFailureAfterSingleRetry() {
        EmbeddingModel delegate = mock(EmbeddingModel.class);
        when(delegate.call(any(EmbeddingRequest.class)))
                .thenThrow(new ResourceAccessException("read timeout"));

        DimensionValidatingEmbeddingModel model =
                new DimensionValidatingEmbeddingModel(delegate);

        assertThrows(ResourceAccessException.class, () -> model.embed("sample text"));
        verify(delegate, times(2)).call(any(EmbeddingRequest.class));
    }
}
