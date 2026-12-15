package com.aman.docqa.qa.dto;

import java.util.UUID;

public record CitationResponse(
        UUID documentId,
        String filename,
        int page,
        String snippet) {
}
