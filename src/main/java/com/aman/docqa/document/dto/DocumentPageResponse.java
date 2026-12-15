package com.aman.docqa.document.dto;

import java.util.List;

import com.aman.docqa.document.Document;

import org.springframework.data.domain.Page;

public record DocumentPageResponse(
        List<DocumentResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    public static DocumentPageResponse from(Page<Document> documents) {
        var items = documents.getContent().stream()
                .map(DocumentResponse::from)
                .toList();
        return new DocumentPageResponse(
                items,
                documents.getNumber(),
                documents.getSize(),
                documents.getTotalElements(),
                documents.getTotalPages());
    }
}
