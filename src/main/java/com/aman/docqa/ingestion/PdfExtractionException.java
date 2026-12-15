package com.aman.docqa.ingestion;

/**
 * Thrown when a PDF cannot be parsed or its text cannot be extracted.
 */
public class PdfExtractionException extends RuntimeException {

    public PdfExtractionException(String message) {
        super(message);
    }

    public PdfExtractionException(String message, Throwable cause) {
        super(message, cause);
    }
}
