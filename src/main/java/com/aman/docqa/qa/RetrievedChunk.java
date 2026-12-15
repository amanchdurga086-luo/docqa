package com.aman.docqa.qa;

import java.util.UUID;

/**
 * A retrieved document chunk with its source metadata and cosine similarity score.
 */
public record RetrievedChunk(
        UUID chunkId,
        UUID documentId,
        String filename,
        int pageNumber,
        String content,
        double similarity) {
}
