package com.aman.docqa.ingestion;

/**
 * Extracted text for a single 1-based PDF page.
 */
public record ExtractedPage(int pageNumber, String text) {
}
