package com.aman.docqa.ingestion;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.aman.docqa.common.retry.RetrySupport;
import com.aman.docqa.common.retry.RetrySupport.BackoffSleeper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Spring AI {@link EmbeddingModel} adapter for Gemini embeddings with batching and exponential backoff.
 */
@Component
public class GeminiEmbeddingGateway implements EmbeddingGateway {

    private static final Logger LOGGER = LoggerFactory.getLogger(GeminiEmbeddingGateway.class);
    private static final String QUERY_RETRIEVAL_PREFIX =
            "Retrieve relevant passages from student notes to answer this question: ";

    private final EmbeddingModel embeddingModel;
    private final EmbeddingProperties properties;
    private final BackoffSleeper sleeper;

    @Autowired
    public GeminiEmbeddingGateway(EmbeddingModel embeddingModel, EmbeddingProperties properties) {
        this(embeddingModel, properties, duration -> Thread.sleep(duration.toMillis()));
    }

    GeminiEmbeddingGateway(EmbeddingModel embeddingModel, EmbeddingProperties properties, BackoffSleeper sleeper) {
        this.embeddingModel = embeddingModel;
        this.properties = properties;
        this.sleeper = sleeper;
    }

    @Override
    public List<float[]> embedDocuments(List<String> texts) {
        if (texts == null) {
            throw new IllegalArgumentException("texts must not be null.");
        }
        if (texts.isEmpty()) {
            return List.of();
        }

        var startNanos = System.nanoTime();
        var batchSize = properties.getBatchSize();
        var totalBatches = (texts.size() + batchSize - 1) / batchSize;
        var allEmbeddings = new ArrayList<float[]>(texts.size());
        long totalTokens = 0L;

        for (int start = 0; start < texts.size(); start += batchSize) {
            int end = Math.min(start + batchSize, texts.size());
            var batch = texts.subList(start, end);
            var response = embedBatchWithRetry(batch);
            totalTokens += extractTotalTokens(response);
            allEmbeddings.addAll(extractOrderedVectors(response, batch.size()));
        }

        var durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        LOGGER.info("event=embeddings_generated texts={} batches={} totalTokens={} durationMs={}",
                texts.size(), totalBatches, totalTokens, durationMs);
        return List.copyOf(allEmbeddings);
    }

    @Override
    public float[] embedQuery(String queryText) {
        if (queryText == null || queryText.isBlank()) {
            throw new IllegalArgumentException("queryText must not be blank.");
        }
        return embedDocuments(List.of(QUERY_RETRIEVAL_PREFIX + queryText.trim())).getFirst();
    }

    private EmbeddingResponse embedBatchWithRetry(List<String> batch) {
        int maxRetries = properties.getMaxRetries();
        int attempt = 0;

        while (true) {
            try {
                return embeddingModel.embedForResponse(batch);
            }
            catch (RuntimeException exception) {
                if (!RetrySupport.isRetryable(exception) || attempt >= maxRetries) {
                    throw new EmbeddingException(
                            "Embedding request failed after " + (attempt + 1) + " attempt(s).", exception);
                }

                var delay = RetrySupport.computeBackoff(
                        attempt, properties.getInitialBackoff(), properties.getMaxBackoff());
                attempt++;
                LOGGER.warn("event=embedding_retry attempt={} maxRetries={} batchSize={} delayMs={}",
                        attempt, maxRetries, batch.size(), delay.toMillis());
                sleepBackoff(delay);
            }
        }
    }

    private List<float[]> extractOrderedVectors(EmbeddingResponse response, int expectedCount) {
        if (response == null || response.getResults() == null || response.getResults().size() != expectedCount) {
            int actual = response == null || response.getResults() == null ? 0 : response.getResults().size();
            throw new EmbeddingException(
                    "Expected " + expectedCount + " embeddings from provider, but received " + actual + ".");
        }

        var vectors = new float[expectedCount][];
        for (int i = 0; i < response.getResults().size(); i++) {
            var item = response.getResults().get(i);
            int targetIndex = item.getIndex() != null ? item.getIndex() : i;
            if (targetIndex < 0 || targetIndex >= expectedCount || vectors[targetIndex] != null) {
                throw new EmbeddingException("Invalid embedding index in provider response: " + targetIndex);
            }
            var vector = item.getOutput();
            validateVector(vector);
            vectors[targetIndex] = vector;
        }
        return List.of(vectors);
    }

    private void validateVector(float[] vector) {
        if (vector == null || vector.length != properties.getExpectedDimensions()) {
            int actualDimensions = vector == null ? 0 : vector.length;
            throw new EmbeddingException(
                    "Expected " + properties.getExpectedDimensions()
                            + " embedding dimensions, but received " + actualDimensions + ".");
        }
        for (float value : vector) {
            if (!Float.isFinite(value)) {
                throw new EmbeddingException("Embedding vector contains non-finite values.");
            }
        }
    }

    private long extractTotalTokens(EmbeddingResponse response) {
        if (response.getMetadata() == null || response.getMetadata().getUsage() == null) {
            return 0L;
        }
        var totalTokens = response.getMetadata().getUsage().getTotalTokens();
        return totalTokens != null ? totalTokens : 0L;
    }

    private void sleepBackoff(Duration delay) {
        if (delay.isZero() || delay.isNegative()) {
            return;
        }
        try {
            sleeper.sleep(delay);
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new EmbeddingException("Interrupted while waiting to retry embedding request.", exception);
        }
    }
}
