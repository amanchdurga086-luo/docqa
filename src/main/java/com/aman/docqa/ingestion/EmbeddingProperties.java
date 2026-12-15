package com.aman.docqa.ingestion;

import java.time.Duration;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for batched Gemini embedding generation and retries.
 */
@Component
@Validated
@ConfigurationProperties(prefix = "app.ingestion.embedding")
public class EmbeddingProperties {

    @Min(1)
    private int batchSize = 20;

    @Min(0)
    private int maxRetries = 3;

    @NotNull
    private Duration initialBackoff = Duration.ofMillis(500);

    @NotNull
    private Duration maxBackoff = Duration.ofSeconds(8);

    @Min(1)
    private int expectedDimensions = DocumentChunk.EMBEDDING_DIMENSIONS;

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public void setMaxRetries(int maxRetries) {
        this.maxRetries = maxRetries;
    }

    public Duration getInitialBackoff() {
        return initialBackoff;
    }

    public void setInitialBackoff(Duration initialBackoff) {
        this.initialBackoff = initialBackoff;
    }

    public Duration getMaxBackoff() {
        return maxBackoff;
    }

    public void setMaxBackoff(Duration maxBackoff) {
        this.maxBackoff = maxBackoff;
    }

    public int getExpectedDimensions() {
        return expectedDimensions;
    }

    public void setExpectedDimensions(int expectedDimensions) {
        this.expectedDimensions = expectedDimensions;
    }
}
