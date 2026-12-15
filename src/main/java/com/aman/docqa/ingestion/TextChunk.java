package com.aman.docqa.ingestion;

/**
 * A single page-bounded chunk with its document-wide 0-based index and 1-based source page number.
 */
public record TextChunk(int chunkIndex, int pageNumber, String content) {

    public TextChunk {
        if (chunkIndex < 0) {
            throw new IllegalArgumentException("chunkIndex must be >= 0.");
        }
        if (pageNumber < 1) {
            throw new IllegalArgumentException("pageNumber must be >= 1.");
        }
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("content must not be blank.");
        }
    }
}
