package com.aman.docqa.ingestion;

import java.util.List;

/**
 * Result of page-based PDF text extraction.
 */
public record ExtractedPdf(int pageCount, List<ExtractedPage> pages) {
}
