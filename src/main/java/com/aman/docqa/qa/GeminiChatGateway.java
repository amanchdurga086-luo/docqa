package com.aman.docqa.qa;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.aman.docqa.common.retry.RetrySupport;
import com.aman.docqa.common.retry.RetrySupport.BackoffSleeper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Spring AI {@link ChatModel} adapter for grounded Gemini Q&A with
 * exponential-backoff retries.
 */
@Component
public class GeminiChatGateway implements QaLlmGateway {

    private static final Logger LOGGER = LoggerFactory.getLogger(GeminiChatGateway.class);
    private static final Pattern CODE_FENCE_PATTERN = Pattern.compile("^```(?:json)?\\s*(.*?)\\s*```$", Pattern.DOTALL);
    private static final Pattern BRACKET_SOURCE_PATTERN = Pattern.compile("\\[(?:Source\\s*)?(\\d+)]",
            Pattern.CASE_INSENSITIVE);

    private final ChatModel chatModel;
    private final QaProperties qaProperties;
    private final ObjectMapper objectMapper;
    private final BackoffSleeper sleeper;

    @Autowired
    public GeminiChatGateway(ChatModel chatModel, QaProperties qaProperties, ObjectMapper objectMapper) {
        this(chatModel, qaProperties, objectMapper, duration -> Thread.sleep(duration.toMillis()));
    }

    GeminiChatGateway(
            ChatModel chatModel,
            QaProperties qaProperties,
            ObjectMapper objectMapper,
            BackoffSleeper sleeper) {
        this.chatModel = chatModel;
        this.qaProperties = qaProperties;
        this.objectMapper = objectMapper;
        this.sleeper = sleeper;
    }

    @Override
    public LlmAnswer generateAnswer(Prompt prompt) {
        if (prompt == null) {
            throw new IllegalArgumentException("prompt must not be null.");
        }

        var startNanos = System.nanoTime();
        var response = callWithRetry(prompt);
        var durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        var totalTokens = extractTotalTokens(response);

        LOGGER.info("event=llm_answer_generated totalTokens={} durationMs={}", totalTokens, durationMs);
        return parseResponse(extractContent(response));
    }

    private ChatResponse callWithRetry(Prompt prompt) {
        int maxRetries = qaProperties.getMaxRetries();
        int attempt = 0;

        while (true) {
            try {
                return chatModel.call(prompt);
            } catch (RuntimeException exception) {

                LOGGER.error(
                        "event=gemini_chat_call_failed attempt={} exceptionType={}",
                        attempt + 1,
                        exception.getClass().getName(),
                        exception);

                if (!RetrySupport.isRetryable(exception) || attempt >= maxRetries) {
                    throw new LlmUnavailableException(
                            "Gemini chat request failed after " + (attempt + 1) + " attempt(s).",
                            exception);
                }

                var delay = RetrySupport.computeBackoff(
                        attempt,
                        qaProperties.getInitialBackoff(),
                        qaProperties.getMaxBackoff());

                attempt++;

                LOGGER.warn(
                        "event=llm_retry attempt={} maxRetries={} delayMs={}",
                        attempt,
                        maxRetries,
                        delay.toMillis());

                sleepBackoff(delay);
            }
            // catch (RuntimeException exception) {
            // if (!RetrySupport.isRetryable(exception) || attempt >= maxRetries) {
            // throw new LlmUnavailableException(
            // "Gemini chat request failed after " + (attempt + 1) + " attempt(s).",
            // exception);
            // }

            // var delay = RetrySupport.computeBackoff(
            // attempt, qaProperties.getInitialBackoff(), qaProperties.getMaxBackoff());
            // attempt++;
            // LOGGER.warn("event=llm_retry attempt={} maxRetries={} delayMs={}",
            // attempt, maxRetries, delay.toMillis());
            // sleepBackoff(delay);
            // }
        }
    }

    private String extractContent(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            throw new LlmUnavailableException("Gemini returned an empty chat response.", null);
        }
        var text = response.getResult().getOutput().getText();
        return text == null ? "" : text.trim();
    }

    private LlmAnswer parseResponse(String rawText) {
        if (rawText.isBlank()) {
            return new LlmAnswer(false, "", List.of());
        }

        var cleaned = stripCodeFence(rawText);
        try {
            var payload = objectMapper.readValue(cleaned, RawLlmPayload.class);
            var answer = payload.answer() == null ? "" : payload.answer().trim();
            var sources = payload.sources() == null ? List.<Integer>of() : payload.sources();
            return new LlmAnswer(payload.found() && !answer.isEmpty(), answer, sources);
        } catch (JacksonException exception) {
            LOGGER.warn("event=llm_non_json_response_fallback");
            var matcher = BRACKET_SOURCE_PATTERN.matcher(cleaned);
            var sources = new ArrayList<Integer>();
            while (matcher.find()) {
                sources.add(Integer.parseInt(matcher.group(1)));
            }
            return new LlmAnswer(true, cleaned, List.copyOf(sources));
        }
    }

    private String stripCodeFence(String rawText) {
        var matcher = CODE_FENCE_PATTERN.matcher(rawText.trim());
        return matcher.matches() ? matcher.group(1).trim() : rawText.trim();
    }

    private long extractTotalTokens(ChatResponse response) {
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
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LlmUnavailableException("Interrupted while waiting to retry Gemini chat request.", exception);
        }
    }

    private record RawLlmPayload(boolean found, String answer, List<Integer> sources) {
    }
}
