package com.aman.docqa.ingestion;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentChunkRepository extends JpaRepository<DocumentChunk, UUID> {

    Optional<DocumentChunk> findByIdAndUser_Id(UUID id, UUID userId);

    List<DocumentChunk> findAllByDocument_IdAndUser_IdOrderByChunkIndexAsc(UUID documentId, UUID userId);

    long deleteByDocument_IdAndUser_Id(UUID documentId, UUID userId);
}
