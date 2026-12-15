package com.aman.docqa.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

@ExtendWith(MockitoExtension.class)
class GeminiEmbeddingGatewayTest {

    @Mock
    private EmbeddingModel embeddingModel;

    private EmbeddingProperties properties;
    private List<Duration> recordedBackoffs;
    private GeminiEmbeddingGateway gateway;

    @BeforeEach
    void setUp() {
        properties = new EmbeddingProperties();
        properties.setBatchSize(2);
        properties.setMaxRetries(3);
        properties.setInitialBackoff(Duration.ofMillis(100));
        properties.setMaxBackoff(Duration.ofMillis(350));
        properties.setExpectedDimensions(3);

        recordedBackoffs = new ArrayList<>();
        gateway = new GeminiEmbeddingGateway(embeddingModel, properties, recordedBackoffs::add);
    }

    @Test
    void embedsTextsInConfiguredBatchesAndPreservesResultOrder() {
        var v0 = new float[] { 0.1f, 0.2f, 0.3f };
        var v1 = new float[] { 0.4f, 0.5f, 0.6f };
        var v2 = new float[] { 0.7f, 0.8f, 0.9f };

        when(embeddingModel.embedForResponse(List.of("chunk-0", "chunk-1")))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(v1, 1), new Embedding(v0, 0))));
        when(embeddingModel.embedForResponse(List.of("chunk-2")))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(v2, 0))));

        var result = gateway.embedDocuments(List.of("chunk-0", "chunk-1", "chunk-2"));

        assertThat(result).containsExactly(v0, v1, v2);
        assertThat(recordedBackoffs).isEmpty();
    }

    @Test
    void retriesTransient429And5xxErrorsWithExponentialBackoffThenSucceeds() {
        var vector = new float[] { 1.0f, 2.0f, 3.0f };
        when(embeddingModel.embedForResponse(List.of("chunk-0")))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.TOO_MANY_REQUESTS, "rate limited", null, null, null))
                .thenThrow(HttpServerErrorException.create(
                        HttpStatus.SERVICE_UNAVAILABLE, "unavailable", null, null, null))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(vector, 0))));

        var result = gateway.embedDocuments(List.of("chunk-0"));

        assertThat(result).containsExactly(vector);
        assertThat(recordedBackoffs).containsExactly(
                Duration.ofMillis(100),
                Duration.ofMillis(200));
    }

    @Test
    void throwsEmbeddingExceptionAfterMaxRetriesExhausted() {
        when(embeddingModel.embedForResponse(anyList()))
                .thenThrow(new TransientAiException("temporary outage"));

        assertThatThrownBy(() -> gateway.embedDocuments(List.of("chunk-0")))
                .isInstanceOf(EmbeddingException.class);

        verify(embeddingModel, times(4)).embedForResponse(List.of("chunk-0"));
        assertThat(recordedBackoffs).containsExactly(
                Duration.ofMillis(100),
                Duration.ofMillis(200),
                Duration.ofMillis(350));
    }

    @Test
    void failsImmediatelyOnNonRetryable4xxError() {
        when(embeddingModel.embedForResponse(anyList()))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.BAD_REQUEST, "bad request", null, null, null));

        assertThatThrownBy(() -> gateway.embedDocuments(List.of("chunk-0")))
                .isInstanceOf(EmbeddingException.class);

        verify(embeddingModel, times(1)).embedForResponse(List.of("chunk-0"));
        assertThat(recordedBackoffs).isEmpty();
    }

    @Test
    void rejectsWrongEmbeddingDimensions() {
        var wrongDim = new float[] { 0.1f, 0.2f };
        when(embeddingModel.embedForResponse(List.of("chunk-0")))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(wrongDim, 0))));

        assertThatThrownBy(() -> gateway.embedDocuments(List.of("chunk-0")))
                .isInstanceOf(EmbeddingException.class)
                .hasMessageContaining("dimensions");
    }

    @Test
    void embedQueryIncludesRetrievalInstructionPrefix() {
        var vector = new float[] { 0.3f, 0.4f, 0.5f };
        when(embeddingModel.embedForResponse(List.of(
                "Retrieve relevant passages from student notes to answer this question: What is paging?")))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(vector, 0))));

        var result = gateway.embedQuery("  What is paging?  ");

        assertThat(result).containsExactly(vector);
    }
}
