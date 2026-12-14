package com.aman.docqa.document;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    Optional<Document> findByIdAndUser_Id(UUID id, UUID userId);

    Optional<Document> findByUser_IdAndContentHash(UUID userId, String contentHash);

    Page<Document> findAllByUser_Id(UUID userId, Pageable pageable);

    boolean existsByUser_IdAndContentHash(UUID userId, String contentHash);

    long countByUser_Id(UUID userId);

    long deleteByIdAndUser_Id(UUID id, UUID userId);
}
