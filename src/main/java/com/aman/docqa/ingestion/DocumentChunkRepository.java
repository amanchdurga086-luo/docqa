package com.aman.docqa.ingestion;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DocumentChunkRepository extends JpaRepository<DocumentChunk, UUID> {

    Optional<DocumentChunk> findByIdAndUser_Id(UUID id, UUID userId);

    List<DocumentChunk> findAllByDocument_IdAndUser_IdOrderByChunkIndexAsc(UUID documentId, UUID userId);

    long deleteByDocument_IdAndUser_Id(UUID documentId, UUID userId);

    @Query(value = """
            SELECT c.id AS id,
                   c.document_id AS documentId,
                   d.original_name AS originalName,
                   c.page_number AS pageNumber,
                   c.content AS content,
                   1 - (c.embedding <=> CAST(:queryEmbedding AS vector)) AS similarity
            FROM document_chunks c
            JOIN documents d ON d.id = c.document_id
            WHERE c.user_id = :userId
              AND d.status = 'READY'
            ORDER BY c.embedding <=> CAST(:queryEmbedding AS vector)
            LIMIT :topK
            """, nativeQuery = true)
    List<RetrievedChunkProjection> findTopSimilarChunks(
            @Param("userId") UUID userId,
            @Param("queryEmbedding") String queryEmbedding,
            @Param("topK") int topK);
}
