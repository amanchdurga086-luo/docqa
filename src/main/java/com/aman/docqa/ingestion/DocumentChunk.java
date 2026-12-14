package com.aman.docqa.ingestion;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

import com.aman.docqa.document.Document;
import com.aman.docqa.user.User;

import org.hibernate.annotations.Array;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

@Entity
@Table(
        name = "document_chunks",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_chunks_position",
                columnNames = { "document_id", "chunk_index" }))
public class DocumentChunk {

    public static final int EMBEDDING_DIMENSIONS = 768;

    @Id
    private UUID id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    private Document document;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @PositiveOrZero
    @Column(name = "chunk_index", nullable = false)
    private int chunkIndex;

    @Positive
    @Column(name = "page_number", nullable = false)
    private int pageNumber;

    @NotBlank
    @Column(nullable = false, columnDefinition = "text")
    private String content;

    @NotNull
    @Array(length = EMBEDDING_DIMENSIONS)
    @JdbcTypeCode(SqlTypes.VECTOR)
    @Column(nullable = false, columnDefinition = "vector(768)")
    private float[] embedding;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DocumentChunk() {
        // Required by JPA.
    }

    public DocumentChunk(
            Document document,
            User user,
            int chunkIndex,
            int pageNumber,
            String content,
            float[] embedding) {
        this.document = document;
        this.user = user;
        this.chunkIndex = chunkIndex;
        this.pageNumber = pageNumber;
        this.content = content;
        this.embedding = copyAndValidateEmbedding(embedding);
    }

    @PrePersist
    void initializePersistenceFields() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public Document getDocument() {
        return document;
    }

    public User getUser() {
        return user;
    }

    public int getChunkIndex() {
        return chunkIndex;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public String getContent() {
        return content;
    }

    public float[] getEmbedding() {
        return Arrays.copyOf(embedding, embedding.length);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    private static float[] copyAndValidateEmbedding(float[] embedding) {
        if (embedding == null || embedding.length != EMBEDDING_DIMENSIONS) {
            throw new IllegalArgumentException("Embedding must contain exactly %d dimensions."
                    .formatted(EMBEDDING_DIMENSIONS));
        }

        var embeddingCopy = Arrays.copyOf(embedding, embedding.length);
        for (var value : embeddingCopy) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException("Embedding values must be finite.");
            }
        }
        return embeddingCopy;
    }
}
