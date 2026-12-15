package com.aman.docqa.qa;

import java.time.Duration;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for RAG retrieval, citation snippets, and Gemini chat retries.
 */
@Component
@Validated
@ConfigurationProperties(prefix = "app.qa")
public class QaProperties {

    @Min(1)
    private int topK = 5;

    @DecimalMin("0.0")
    @DecimalMax("1.0")
    private double similarityThreshold = 0.45;

    @Min(20)
    private int snippetMaxLength = 200;

    @Min(0)
    private int maxRetries = 3;

    @NotNull
    private Duration initialBackoff = Duration.ofMillis(500);

    @NotNull
    private Duration maxBackoff = Duration.ofSeconds(8);

    public int getTopK() {
        return topK;
    }

    public void setTopK(int topK) {
        this.topK = topK;
    }

    public double getSimilarityThreshold() {
        return similarityThreshold;
    }

    public void setSimilarityThreshold(double similarityThreshold) {
        this.similarityThreshold = similarityThreshold;
    }

    public int getSnippetMaxLength() {
        return snippetMaxLength;
    }

    public void setSnippetMaxLength(int snippetMaxLength) {
        this.snippetMaxLength = snippetMaxLength;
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
}
