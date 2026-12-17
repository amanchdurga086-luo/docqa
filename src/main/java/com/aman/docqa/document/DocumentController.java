package com.aman.docqa.document;

import java.net.URI;
import java.util.UUID;

import com.aman.docqa.document.dto.DocumentPageResponse;
import com.aman.docqa.document.dto.DocumentResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/documents")
@Tag(name = "Documents", description = "Upload, list, inspect, and delete user-owned PDFs")
@SecurityRequirement(name = "bearerAuth")
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @PostMapping
    @Operation(summary = "Upload a PDF document for async ingestion")
    public ResponseEntity<DocumentResponse> create(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        var document = documentService.create(currentUserId(jwt), file);
        var location = URI.create("/api/v1/documents/" + document.getId());
        return ResponseEntity.accepted()
                .location(location)
                .body(DocumentResponse.from(document));
    }

    @GetMapping
    @Operation(summary = "List the caller's documents newest first")
    public DocumentPageResponse list(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var documents = documentService.list(currentUserId(jwt), page, size);
        return DocumentPageResponse.from(documents);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a single document and its ingestion status")
    public DocumentResponse get(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id) {
        var document = documentService.get(currentUserId(jwt), id);
        return DocumentResponse.from(document);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a document, its chunks, and its stored file")
    public void delete(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id) {
        documentService.delete(currentUserId(jwt), id);
    }

    private UUID currentUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new IllegalStateException("Authenticated JWT subject is missing.");
        }
        return UUID.fromString(jwt.getSubject());
    }
}
