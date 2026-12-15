package com.aman.docqa.ingestion;

import java.util.List;

/**
 * Integration boundary for generating vector embeddings from text.
 */
public interface EmbeddingGateway {

    /**
     * Generates embeddings for the given document chunk texts in the same order.
     */
    List<float[]> embedDocuments(List<String> texts);

    /**
     * Generates a single embedding vector for a user query.
     */
    float[] embedQuery(String queryText);
}
