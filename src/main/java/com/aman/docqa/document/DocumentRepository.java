package com.aman.docqa.document;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    Optional<Document> findByIdAndUser_Id(UUID id, UUID userId);

    Optional<Document> findByUser_IdAndContentHash(UUID userId, String contentHash);

    Page<Document> findAllByUser_Id(UUID userId, Pageable pageable);

    boolean existsByUser_IdAndContentHash(UUID userId, String contentHash);

    boolean existsByUser_IdAndStatus(UUID userId, DocumentStatus status);

    long countByUser_Id(UUID userId);

    long deleteByIdAndUser_Id(UUID id, UUID userId);

    @Modifying
    @Query("""
            UPDATE Document d
               SET d.status = :failedStatus,
                   d.failureReason = :failureReason,
                   d.updatedAt = :updatedAt
             WHERE d.status = :processingStatus
               AND d.updatedAt < :cutoff
            """)
    int markStaleProcessingAsFailed(
            @Param("processingStatus") DocumentStatus processingStatus,
            @Param("failedStatus") DocumentStatus failedStatus,
            @Param("failureReason") String failureReason,
            @Param("cutoff") Instant cutoff,
            @Param("updatedAt") Instant updatedAt);
}
