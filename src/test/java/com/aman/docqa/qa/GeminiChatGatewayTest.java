package com.aman.docqa.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class GeminiChatGatewayTest {

    @Mock
    private ChatModel chatModel;

    private QaProperties qaProperties;
    private List<Duration> recordedBackoffs;
    private GeminiChatGateway gateway;

    @BeforeEach
    void setUp() {
        qaProperties = new QaProperties();
        qaProperties.setMaxRetries(3);
        qaProperties.setInitialBackoff(Duration.ofMillis(100));
        qaProperties.setMaxBackoff(Duration.ofMillis(350));
        recordedBackoffs = new ArrayList<>();
        gateway = new GeminiChatGateway(chatModel, qaProperties, new ObjectMapper(), recordedBackoffs::add);
    }

    @Test
    void parsesJsonPayloadIncludingMarkdownFencedResponse() {
        var prompt = new Prompt("test");
        var response = new ChatResponse(List.of(new Generation(new AssistantMessage("""
                ```json
                {"found": true, "answer": "Threads share memory.", "sources": [1, 2]}
                ```
                """))));
        when(chatModel.call(prompt)).thenReturn(response);

        var answer = gateway.generateAnswer(prompt);

        assertThat(answer.found()).isTrue();
        assertThat(answer.answer()).isEqualTo("Threads share memory.");
        assertThat(answer.sources()).containsExactly(1, 2);
    }

    @Test
    void retries429And5xxWithExponentialBackoffThenSucceeds() {
        var prompt = new Prompt("test");
        var okResponse = new ChatResponse(List.of(new Generation(new AssistantMessage(
                "{\"found\":true,\"answer\":\"Paged memory\",\"sources\":[1]}"))));

        when(chatModel.call(prompt))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.TOO_MANY_REQUESTS, "rate limit", null, null, null))
                .thenThrow(HttpServerErrorException.create(
                        HttpStatus.BAD_GATEWAY, "bad gateway", null, null, null))
                .thenReturn(okResponse);

        var answer = gateway.generateAnswer(prompt);

        assertThat(answer.found()).isTrue();
        assertThat(answer.answer()).isEqualTo("Paged memory");
        assertThat(recordedBackoffs).containsExactly(
                Duration.ofMillis(100),
                Duration.ofMillis(200));
    }

    @Test
    void throwsLlmUnavailableAfterMaxRetries() {
        var prompt = new Prompt("test");
        when(chatModel.call(prompt)).thenThrow(new TransientAiException("outage"));

        assertThatThrownBy(() -> gateway.generateAnswer(prompt))
                .isInstanceOf(LlmUnavailableException.class);
        verify(chatModel, times(4)).call(prompt);
    }

    @Test
    void failsFastWithoutRetryOn400() {
        var prompt = new Prompt("test");
        when(chatModel.call(prompt)).thenThrow(
                HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "invalid", null, null, null));

        assertThatThrownBy(() -> gateway.generateAnswer(prompt))
                .isInstanceOf(LlmUnavailableException.class);
        verify(chatModel, times(1)).call(any(Prompt.class));
        assertThat(recordedBackoffs).isEmpty();
    }
}
