package com.aman.docqa.ingestion;

import java.util.UUID;

/**
 * Native pgvector similarity query projection for document chunks joined with document metadata.
 */
public interface RetrievedChunkProjection {

    UUID getId();

    UUID getDocumentId();

    String getOriginalName();

    int getPageNumber();

    String getContent();

    double getSimilarity();
}
