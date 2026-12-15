package com.aman.docqa.qa;

/**
 * Thrown when Gemini chat or embedding services are unavailable after retries.
 */
public class LlmUnavailableException extends RuntimeException {

    public LlmUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
