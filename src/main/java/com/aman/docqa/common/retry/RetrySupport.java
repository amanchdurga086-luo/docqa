package com.aman.docqa.common.retry;

import java.io.IOException;
import java.time.Duration;

import com.google.genai.errors.ApiException;

import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;

/**
 * Shared retry classification and exponential backoff calculation for Gemini API calls.
 */
public final class RetrySupport {

    private RetrySupport() {
    }

    public static boolean isRetryable(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof TransientAiException
                    || current instanceof ResourceAccessException
                    || current instanceof IOException) {
                return true;
            }
            if (current instanceof HttpStatusCodeException httpException) {
                int status = httpException.getStatusCode().value();
                return status == 429 || status >= 500;
            }
            if (current instanceof ApiException apiException) {
                int code = apiException.code();
                return code == 429 || code >= 500;
            }
            current = current.getCause();
        }
        return false;
    }

    public static Duration computeBackoff(int retryAttemptIndex, Duration initialBackoff, Duration maxBackoff) {
        long multiplier = 1L << Math.min(retryAttemptIndex, 20);
        long candidateMs = initialBackoff.toMillis() * multiplier;
        long cappedMs = Math.min(candidateMs, maxBackoff.toMillis());
        return Duration.ofMillis(Math.max(0L, cappedMs));
    }

    @FunctionalInterface
    public interface BackoffSleeper {
        void sleep(Duration duration) throws InterruptedException;
    }
}
