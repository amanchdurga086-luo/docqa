package com.aman.docqa.ingestion;

/**
 * Thrown when embedding generation fails after configured retries or returns invalid vectors.
 */
public class EmbeddingException extends RuntimeException {

    public EmbeddingException(String message) {
        super(message);
    }

    public EmbeddingException(String message, Throwable cause) {
        super(message, cause);
    }
}
