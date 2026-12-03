package com.docintel.backend.service;

import com.docintel.backend.common.exception.AiServiceException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Slf4j
public class GeminiEmbeddingModel extends AbstractEmbeddingModel {

    private static final String EMBEDDINGS_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/"
                    + "gemini-embedding-001:batchEmbedContents";
    private static final String MODEL = "gemini-embedding-001";
    private static final int DIMENSIONS = 768;

    private final String apiKey;
    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GeminiEmbeddingModel(String apiKey) {
        this.apiKey = apiKey;
        this.embeddingDimensions.set(DIMENSIONS);
    }

    @Override
    public float[] embed(Document document) {
        return embed(getEmbeddingContent(document));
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
                .toList();
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> texts = request.getInstructions();
        if (texts == null || texts.isEmpty()) {
            return new EmbeddingResponse(List.of());
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new AiServiceException("Gemini API key is not configured.");
        }

        List<Map<String, Object>> requests = new ArrayList<>(texts.size());
        for (String text : texts) {
            Map<String, Object> content = Map.of(
                    "parts", List.of(Map.of("text", text))
            );
            Map<String, Object> embedRequest = new LinkedHashMap<>();
            embedRequest.put("model", "models/" + MODEL);
            embedRequest.put("content", content);
            embedRequest.put("outputDimensionality", DIMENSIONS);
            requests.add(embedRequest);
        }

        Map<String, Object> payload = Map.of("requests", requests);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-goog-api-key", apiKey);

        String rawResponse;
        try {
            rawResponse = restTemplate.postForObject(
                    EMBEDDINGS_URL,
                    new HttpEntity<>(payload, headers),
                    String.class
            );
        } catch (HttpStatusCodeException ex) {
            log.error("Gemini embeddings returned HTTP {}: {}",
                    ex.getStatusCode(), ex.getResponseBodyAsString(), ex);
            throw new AiServiceException("Gemini embeddings request failed.", ex);
        } catch (RestClientException ex) {
            log.error("Gemini embeddings request failed: {}", ex.getMessage(), ex);
            throw new AiServiceException("Gemini embeddings request failed.", ex);
        }

        JsonNode response;
        try {
            response = objectMapper.readTree(rawResponse);
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            throw new AiServiceException(
                    "Gemini returned an invalid embeddings JSON response.", ex
            );
        }

        JsonNode embeddingsNode = response == null ? null : response.get("embeddings");
        if (embeddingsNode == null || !embeddingsNode.isArray()
                || embeddingsNode.size() != texts.size()) {
            throw new AiServiceException("Gemini returned an invalid embeddings response.");
        }

        List<JsonNode> rows = StreamSupport.stream(embeddingsNode.spliterator(), false)
                .toList();
        List<Embedding> embeddings = new ArrayList<>(rows.size());

        for (int position = 0; position < rows.size(); position++) {
            JsonNode vectorNode = rows.get(position).get("values");
            if (vectorNode == null || !vectorNode.isArray() || vectorNode.size() != DIMENSIONS) {
                throw new AiServiceException("Gemini returned an embedding with an invalid dimension.");
            }

            float[] vector = new float[DIMENSIONS];
            for (int dimension = 0; dimension < DIMENSIONS; dimension++) {
                vector[dimension] = vectorNode.get(dimension).floatValue();
            }
            embeddings.add(new Embedding(vector, position));
        }

        return new EmbeddingResponse(embeddings);
    }
}
