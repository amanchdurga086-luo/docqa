package com.aman.docqa.ingestion;

import org.springframework.core.io.Resource;

/**
 * Integration boundary for extracting page-indexed text from a stored PDF.
 */
public interface PdfTextExtractor {

    /**
     * Extracts total page count and non-blank page texts in 1-based page order.
     */
    ExtractedPdf extract(Resource pdfResource);
}
