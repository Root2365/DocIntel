package com.docintel.backend.Service;

import com.docintel.backend.Common.Exception.AiServiceException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
public class CloudflareEmbeddingModel extends AbstractEmbeddingModel {

    private static final int DIMENSIONS = 768;
    private static final int BATCH_SIZE = 50;

    private final String accountId;
    private final String apiToken;
    private final String model;
    private final URI embeddingsUri;
    private final RestTemplate restTemplate = createRestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public CloudflareEmbeddingModel(String accountId, String apiToken, String model) {
        this.accountId = accountId;
        this.apiToken = apiToken;
        this.model = model;
        this.embeddingsUri = UriComponentsBuilder
                .fromUriString("https://api.cloudflare.com/client/v4/accounts")
                .pathSegment(accountId == null ? "" : accountId.trim(), "ai", "v1", "embeddings")
                .build()
                .encode()
                .toUri();
        this.embeddingDimensions.set(DIMENSIONS);
    }

    private static RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(30));
        return new RestTemplate(requestFactory);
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
        if (accountId == null || accountId.isBlank()) {
            throw new AiServiceException("Cloudflare account ID is not configured.");
        }
        if (apiToken == null || apiToken.isBlank()) {
            throw new AiServiceException("Cloudflare API token is not configured.");
        }
        if (model == null || model.isBlank()) {
            throw new AiServiceException("Cloudflare embedding model is not configured.");
        }

        List<Embedding> embeddings = new ArrayList<>(texts.size());
        for (int start = 0; start < texts.size(); start += BATCH_SIZE) {
            int end = Math.min(start + BATCH_SIZE, texts.size());
            List<float[]> vectors = requestBatch(texts.subList(start, end));
            for (int index = 0; index < vectors.size(); index++) {
                embeddings.add(new Embedding(vectors.get(index), start + index));
            }
        }
        return new EmbeddingResponse(embeddings);
    }

    private List<float[]> requestBatch(List<String> texts) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiToken);

        String rawResponse;
        try {
            rawResponse = restTemplate.postForObject(
                    embeddingsUri,
                    new HttpEntity<>(Map.of("model", model, "input", texts), headers),
                    String.class
            );
        } catch (HttpStatusCodeException ex) {
            log.error("Cloudflare embeddings returned HTTP {}: {}",
                    ex.getStatusCode(), ex.getResponseBodyAsString(), ex);
            throw new AiServiceException("Cloudflare embeddings request failed.", ex);
        } catch (RestClientException ex) {
            log.error("Cloudflare embeddings request failed: {}", ex.getMessage(), ex);
            throw new AiServiceException("Cloudflare embeddings request failed.", ex);
        }

        try {
            JsonNode response = objectMapper.readTree(rawResponse);
            JsonNode data = response == null ? null : response.get("data");
            if (data == null || !data.isArray() || data.size() != texts.size()) {
                throw new AiServiceException("Cloudflare returned an invalid embeddings response.");
            }

            float[][] vectors = new float[texts.size()][];
            for (int position = 0; position < data.size(); position++) {
                JsonNode row = data.get(position);
                if (row == null || !row.isObject()) {
                    throw new AiServiceException("Cloudflare returned an invalid embeddings response.");
                }
                JsonNode indexNode = row.get("index");
                int index = position;
                if (indexNode != null) {
                    if (!indexNode.canConvertToInt()) {
                        throw new AiServiceException(
                                "Cloudflare returned an invalid embeddings response."
                        );
                    }
                    index = indexNode.intValue();
                }
                if (index < 0 || index >= vectors.length || vectors[index] != null) {
                    throw new AiServiceException("Cloudflare returned an invalid embeddings response.");
                }

                JsonNode embedding = row.get("embedding");
                if (embedding == null || !embedding.isArray() || embedding.size() != DIMENSIONS) {
                    throw new AiServiceException(
                            "Cloudflare returned an embedding with an invalid dimension."
                    );
                }

                float[] vector = new float[DIMENSIONS];
                for (int dimension = 0; dimension < DIMENSIONS; dimension++) {
                    JsonNode value = embedding.get(dimension);
                    if (value == null || !value.isNumber()
                            || !Float.isFinite(value.floatValue())) {
                        throw new AiServiceException(
                                "Cloudflare returned an invalid embedding value."
                        );
                    }
                    vector[dimension] = value.floatValue();
                }
                vectors[index] = vector;
            }

            List<float[]> result = new ArrayList<>(vectors.length);
            for (float[] vector : vectors) {
                if (vector == null) {
                    throw new AiServiceException(
                            "Cloudflare returned an incomplete embeddings response."
                    );
                }
                result.add(vector);
            }
            return result;
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            log.error("Cloudflare returned an invalid embeddings JSON response: {}", ex.getMessage(), ex);
            throw new AiServiceException(
                    "Cloudflare returned an invalid embeddings JSON response.", ex
            );
        }
    }
}
