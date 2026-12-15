package com.aman.docqa.document;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aman.docqa.common.error.GlobalExceptionHandler;
import com.aman.docqa.common.error.ProblemDetailsFactory;
import com.aman.docqa.common.error.SecurityProblemHandler;
import com.aman.docqa.common.error.ServiceBusyException;
import com.aman.docqa.config.SecurityConfig;
import com.aman.docqa.user.User;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DocumentController.class)
@Import({ SecurityConfig.class, SecurityProblemHandler.class, GlobalExceptionHandler.class, ProblemDetailsFactory.class })
@TestPropertySource(properties = "app.jwt.secret=test-jwt-secret-must-be-at-least-32-bytes-long")
class DocumentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DocumentService documentService;

    @Test
    void endpointsRequireAuthentication() throws Exception {
        var docId = UUID.randomUUID();

        mockMvc.perform(multipart("/api/v1/documents"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/documents"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/documents/{id}", docId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/documents/{id}", docId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createReturnsAcceptedWithLocationAndDocumentBody() throws Exception {
        var userId = UUID.randomUUID();
        var docId = UUID.randomUUID();
        var now = Instant.parse("2026-12-08T10:15:42Z");
        var document = createDocument(userId, docId, "os-notes.pdf", 2457600L, DocumentStatus.PROCESSING, now);
        var file = new MockMultipartFile("file", "os-notes.pdf", "application/pdf", "%PDF-1.7".getBytes());

        when(documentService.create(eq(userId), any())).thenReturn(document);

        mockMvc.perform(multipart("/api/v1/documents")
                        .file(file)
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/api/v1/documents/" + docId))
                .andExpect(jsonPath("$.id").value(docId.toString()))
                .andExpect(jsonPath("$.originalName").value("os-notes.pdf"))
                .andExpect(jsonPath("$.sizeBytes").value(2457600))
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.pageCount").isEmpty())
                .andExpect(jsonPath("$.failureReason").isEmpty())
                .andExpect(jsonPath("$.createdAt").value("2026-12-08T10:15:42Z"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-08T10:15:42Z"));
    }

    @Test
    void createPropagatesValidationErrorAsProblemDetail() throws Exception {
        var userId = UUID.randomUUID();
        when(documentService.create(eq(userId), any()))
                .thenThrow(new DocumentUploadValidationException(DocumentUploadValidationError.FILE_MISSING));

        mockMvc.perform(multipart("/api/v1/documents")
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("FILE_MISSING"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void createReturnsServiceUnavailableProblemDetailWhenIngestionQueueIsFull() throws Exception {
        var userId = UUID.randomUUID();
        var file = new MockMultipartFile("file", "os-notes.pdf", "application/pdf", "%PDF-1.7".getBytes());

        when(documentService.create(eq(userId), any()))
                .thenThrow(new ServiceBusyException("Ingestion queue is full.", new RuntimeException("full")));

        mockMvc.perform(multipart("/api/v1/documents")
                        .file(file)
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("SERVICE_BUSY"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void listReturnsPagedDocumentsForAuthenticatedOwner() throws Exception {
        var userId = UUID.randomUUID();
        var docId = UUID.randomUUID();
        var now = Instant.parse("2026-12-08T10:15:42Z");
        var document = createDocument(userId, docId, "os-notes.pdf", 2457600L, DocumentStatus.READY, now);
        ReflectionTestUtils.setField(document, "pageCount", 10);
        var page = new PageImpl<>(List.of(document), PageRequest.of(0, 20), 1);

        when(documentService.list(userId, 0, 20)).thenReturn(page);

        mockMvc.perform(get("/api/v1/documents")
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(docId.toString()))
                .andExpect(jsonPath("$.content[0].status").value("READY"))
                .andExpect(jsonPath("$.content[0].pageCount").value(10))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void listRejectsOutOfBoundsPaginationParameters() throws Exception {
        var userId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/documents")
                        .param("page", "-1")
                        .param("size", "101")
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void getReturnsDocumentForOwnerAndNotFoundForForeignOrMissingDocument() throws Exception {
        var userId = UUID.randomUUID();
        var ownedDocId = UUID.randomUUID();
        var foreignDocId = UUID.randomUUID();
        var now = Instant.parse("2026-12-08T10:15:42Z");
        var document = createDocument(userId, ownedDocId, "notes.pdf", 512L, DocumentStatus.READY, now);

        when(documentService.get(userId, ownedDocId)).thenReturn(document);
        when(documentService.get(userId, foreignDocId)).thenThrow(new DocumentNotFoundException(foreignDocId));

        mockMvc.perform(get("/api/v1/documents/{id}", ownedDocId)
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ownedDocId.toString()))
                .andExpect(jsonPath("$.originalName").value("notes.pdf"));

        mockMvc.perform(get("/api/v1/documents/{id}", foreignDocId)
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("DOCUMENT_NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("No document with this id exists."))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void getRejectsInvalidUuidPathVariable() throws Exception {
        var userId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/documents/not-a-uuid")
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("id"));
    }

    @Test
    void deleteReturnsNoContentForOwnerAndNotFoundForForeignOrMissingDocument() throws Exception {
        var userId = UUID.randomUUID();
        var ownedDocId = UUID.randomUUID();
        var foreignDocId = UUID.randomUUID();

        doThrow(new DocumentNotFoundException(foreignDocId)).when(documentService).delete(userId, foreignDocId);

        mockMvc.perform(delete("/api/v1/documents/{id}", ownedDocId)
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isNoContent());

        verify(documentService).delete(userId, ownedDocId);

        mockMvc.perform(delete("/api/v1/documents/{id}", foreignDocId)
                        .with(jwt().jwt(token -> token.subject(userId.toString()))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("DOCUMENT_NOT_FOUND"));
    }

    private Document createDocument(
            UUID userId,
            UUID docId,
            String originalName,
            long sizeBytes,
            DocumentStatus status,
            Instant timestamp) {
        var user = new User("student@example.com", "hashed-password");
        ReflectionTestUtils.setField(user, "id", userId);
        var document = new Document(user, originalName, UUID.randomUUID().toString(), "a".repeat(64), sizeBytes);
        ReflectionTestUtils.setField(document, "id", docId);
        ReflectionTestUtils.setField(document, "status", status);
        ReflectionTestUtils.setField(document, "createdAt", timestamp);
        ReflectionTestUtils.setField(document, "updatedAt", timestamp);
        return document;
    }
}
