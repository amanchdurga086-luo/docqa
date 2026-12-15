package com.aman.docqa.document.dto;

import java.time.Instant;
import java.util.UUID;

import com.aman.docqa.document.Document;
import com.aman.docqa.document.DocumentStatus;

public record DocumentResponse(
        UUID id,
        String originalName,
        long sizeBytes,
        DocumentStatus status,
        Integer pageCount,
        String failureReason,
        Instant createdAt,
        Instant updatedAt) {

    public static DocumentResponse from(Document document) {
        return new DocumentResponse(
                document.getId(),
                document.getOriginalName(),
                document.getSizeBytes(),
                document.getStatus(),
                document.getPageCount(),
                document.getFailureReason(),
                document.getCreatedAt(),
                document.getUpdatedAt());
    }
}
