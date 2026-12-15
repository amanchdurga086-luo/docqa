package com.aman.docqa.document;

import java.time.Instant;
import java.util.UUID;

import com.aman.docqa.user.User;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@Entity
@Table(
        name = "documents",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_documents_user_hash",
                columnNames = { "user_id", "content_hash" }))
public class Document {

    private static final int MAX_FAILURE_REASON_LENGTH = 500;

    @Id
    private UUID id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @NotBlank
    @Size(max = 255)
    @Column(name = "original_name", nullable = false, length = 255)
    private String originalName;

    @NotBlank
    @Size(max = 255)
    @Column(name = "storage_key", nullable = false, length = 255)
    private String storageKey;

    @NotBlank
    @Pattern(regexp = "(?i)[0-9a-f]{64}")
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "content_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String contentHash;

    @PositiveOrZero
    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @PositiveOrZero
    @Column(name = "page_count")
    private Integer pageCount;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DocumentStatus status;

    @Size(max = 500)
    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Document() {
        // Required by JPA.
    }

    public Document(User user, String originalName, String storageKey, String contentHash, long sizeBytes) {
        this.user = user;
        this.originalName = originalName;
        this.storageKey = storageKey;
        this.contentHash = contentHash;
        this.sizeBytes = sizeBytes;
        this.status = DocumentStatus.PROCESSING;
    }

    @PrePersist
    void initializePersistenceFields() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        var now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    void updateTimestamp() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public String getOriginalName() {
        return originalName;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getContentHash() {
        return contentHash;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public Integer getPageCount() {
        return pageCount;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void updatePageCount(int pageCount) {
        this.pageCount = pageCount;
    }

    public void markReady(int pageCount) {
        this.pageCount = pageCount;
        this.status = DocumentStatus.READY;
        this.failureReason = null;
    }

    public void markFailed(String failureReason) {
        markFailed(this.pageCount, failureReason);
    }

    public void markFailed(Integer pageCount, String failureReason) {
        this.pageCount = pageCount;
        this.status = DocumentStatus.FAILED;
        this.failureReason = normalizeFailureReason(failureReason);
    }

    private static String normalizeFailureReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Processing failed.";
        }
        var trimmed = reason.trim();
        return trimmed.length() <= MAX_FAILURE_REASON_LENGTH
                ? trimmed
                : trimmed.substring(0, MAX_FAILURE_REASON_LENGTH);
    }
}
