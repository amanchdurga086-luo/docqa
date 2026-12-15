package com.aman.docqa.qa;

import java.util.List;
import java.util.UUID;

import com.aman.docqa.document.DocumentRepository;
import com.aman.docqa.document.DocumentStatus;
import com.aman.docqa.ingestion.DocumentChunkRepository;
import com.aman.docqa.ingestion.EmbeddingException;
import com.aman.docqa.ingestion.EmbeddingGateway;
import com.aman.docqa.ingestion.RetrievedChunkProjection;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Retrieves top-k relevant chunks scoped strictly to a user's READY documents via pgvector cosine similarity.
 */
@Service
public class RetrievalService {

    private static final Logger LOGGER = LoggerFactory.getLogger(RetrievalService.class);

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository documentChunkRepository;
    private final EmbeddingGateway embeddingGateway;
    private final QaProperties qaProperties;

    public RetrievalService(
            DocumentRepository documentRepository,
            DocumentChunkRepository documentChunkRepository,
            EmbeddingGateway embeddingGateway,
            QaProperties qaProperties) {
        this.documentRepository = documentRepository;
        this.documentChunkRepository = documentChunkRepository;
        this.embeddingGateway = embeddingGateway;
        this.qaProperties = qaProperties;
    }

    @Transactional(readOnly = true)
    public List<RetrievedChunk> retrieve(UUID userId, String question) {
        if (!documentRepository.existsByUser_IdAndStatus(userId, DocumentStatus.READY)) {
            LOGGER.info("event=retrieval_skipped reason=no_ready_documents userId={}", userId);
            return List.of();
        }

        float[] queryEmbedding;
        try {
            queryEmbedding = embeddingGateway.embedQuery(question);
        }
        catch (EmbeddingException exception) {
            throw new LlmUnavailableException("Unable to embed question.", exception);
        }

        var vectorLiteral = toPgVectorLiteral(queryEmbedding);
        var candidates = documentChunkRepository.findTopSimilarChunks(
                userId,
                vectorLiteral,
                qaProperties.getTopK());

        double threshold = qaProperties.getSimilarityThreshold();
        var filtered = candidates.stream()
                .filter(candidate -> candidate.getSimilarity() >= threshold)
                .map(this::toRetrievedChunk)
                .toList();

        LOGGER.info("event=retrieval_completed userId={} candidates={} aboveThreshold={}",
                userId, candidates.size(), filtered.size());
        return filtered;
    }

    private RetrievedChunk toRetrievedChunk(RetrievedChunkProjection projection) {
        return new RetrievedChunk(
                projection.getId(),
                projection.getDocumentId(),
                projection.getOriginalName(),
                projection.getPageNumber(),
                projection.getContent(),
                projection.getSimilarity());
    }

    static String toPgVectorLiteral(float[] embedding) {
        if (embedding == null || embedding.length == 0) {
            throw new IllegalArgumentException("Query embedding must not be empty.");
        }
        var builder = new StringBuilder(embedding.length * 10 + 2);
        builder.append('[');
        for (int i = 0; i < embedding.length; i++) {
            if (i > 0) {
                builder.append(',');
            }
            if (!Float.isFinite(embedding[i])) {
                throw new IllegalArgumentException("Query embedding contains non-finite value.");
            }
            builder.append(embedding[i]);
        }
        builder.append(']');
        return builder.toString();
    }
}
