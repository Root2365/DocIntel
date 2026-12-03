package com.docintel.backend.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.docintel.backend.common.exception.AiServiceException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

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
}
