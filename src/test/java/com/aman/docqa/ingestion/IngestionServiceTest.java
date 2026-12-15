package com.aman.docqa.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aman.docqa.document.Document;
import com.aman.docqa.document.DocumentRepository;
import com.aman.docqa.document.DocumentStatus;
import com.aman.docqa.document.DocumentUploadProperties;
import com.aman.docqa.document.storage.FileStorageService;
import com.aman.docqa.document.storage.StoredFileNotFoundException;
import com.aman.docqa.user.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class IngestionServiceTest {

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private DocumentChunkRepository documentChunkRepository;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private PdfTextExtractor pdfTextExtractor;

    @Mock
    private EmbeddingGateway embeddingGateway;

    private DocumentUploadProperties uploadProperties;
    private IngestionService ingestionService;

    private UUID userId;
    private UUID documentId;
    private String storageKey;
    private User user;
    private Document document;

    @BeforeEach
    void setUp() {
        uploadProperties = new DocumentUploadProperties();
        ingestionService = new IngestionService(
                documentRepository,
                documentChunkRepository,
                fileStorageService,
                pdfTextExtractor,
                new Chunker(new ChunkingProperties()),
                embeddingGateway,
                uploadProperties,
                TransactionOperations.withoutTransaction());

        userId = UUID.randomUUID();
        documentId = UUID.randomUUID();
        storageKey = UUID.randomUUID().toString();

        user = new User("student@example.com", "hashed-password");
        ReflectionTestUtils.setField(user, "id", userId);
        document = new Document(user, "notes.pdf", storageKey, "a".repeat(64), 1024L);
        ReflectionTestUtils.setField(document, "id", documentId);
    }

    @Test
    @SuppressWarnings("unchecked")
    void ingestDocumentPersistsChunksWithEmbeddingsAndMarksReady() {
        var resource = new ByteArrayResource(new byte[] { 1, 2, 3 });
        var v1 = new float[DocumentChunk.EMBEDDING_DIMENSIONS];
        var v2 = new float[DocumentChunk.EMBEDDING_DIMENSIONS];
        v1[0] = 0.25f;
        v2[0] = 0.75f;

        when(documentRepository.findById(documentId)).thenReturn(Optional.of(document));
        when(fileStorageService.load(storageKey)).thenReturn(resource);
        when(pdfTextExtractor.extract(resource)).thenReturn(new ExtractedPdf(
                2,
                List.of(new ExtractedPage(1, "Page 1 text"), new ExtractedPage(2, "Page 2 text"))));
        when(embeddingGateway.embedDocuments(List.of("Page 1 text", "Page 2 text")))
                .thenReturn(List.of(v1, v2));

        ingestionService.ingestDocument(documentId);

        assertThat(document.getPageCount()).isEqualTo(2);
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.READY);
        assertThat(document.getFailureReason()).isNull();
        assertThat(user.getDocumentsVersion()).isEqualTo(1L);

        ArgumentCaptor<List<DocumentChunk>> chunksCaptor = ArgumentCaptor.forClass(List.class);
        verify(documentChunkRepository).saveAllAndFlush(chunksCaptor.capture());
        var savedChunks = chunksCaptor.getValue();
        assertThat(savedChunks).hasSize(2);
        assertThat(savedChunks.get(0).getChunkIndex()).isZero();
        assertThat(savedChunks.get(0).getPageNumber()).isEqualTo(1);
        assertThat(savedChunks.get(0).getContent()).isEqualTo("Page 1 text");
        assertThat(savedChunks.get(0).getUser()).isSameAs(user);
        assertThat(savedChunks.get(1).getChunkIndex()).isEqualTo(1);
        assertThat(savedChunks.get(1).getPageNumber()).isEqualTo(2);
        verify(documentRepository).saveAndFlush(document);
    }

    @Test
    void ingestDocumentExitsQuietlyWhenDocumentDeletedBeforeChunkInsert() {
        var resource = new ByteArrayResource(new byte[] { 1, 2, 3 });
        var vector = new float[DocumentChunk.EMBEDDING_DIMENSIONS];

        when(documentRepository.findById(documentId)).thenReturn(Optional.of(document));
        when(fileStorageService.load(storageKey)).thenReturn(resource);
        when(pdfTextExtractor.extract(resource)).thenReturn(new ExtractedPdf(
                1,
                List.of(new ExtractedPage(1, "Page 1 text"))));
        when(embeddingGateway.embedDocuments(List.of("Page 1 text"))).thenReturn(List.of(vector));
        when(documentChunkRepository.saveAllAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("fk_document_deleted"));
        when(documentRepository.existsById(documentId)).thenReturn(false);

        ingestionService.ingestDocument(documentId);

        assertThat(document.getStatus()).isEqualTo(DocumentStatus.PROCESSING);
        assertThat(user.getDocumentsVersion()).isZero();
    }

    @Test
    void ingestDocumentMarksFailedWhenEmbeddingGenerationFails() {
        var resource = new ByteArrayResource(new byte[] { 1, 2, 3 });
        when(documentRepository.findById(documentId)).thenReturn(Optional.of(document));
        when(fileStorageService.load(storageKey)).thenReturn(resource);
        when(pdfTextExtractor.extract(resource)).thenReturn(new ExtractedPdf(
                1,
                List.of(new ExtractedPage(1, "Page 1 text"))));
        when(embeddingGateway.embedDocuments(List.of("Page 1 text")))
                .thenThrow(new EmbeddingException("Gemini unavailable"));

        ingestionService.ingestDocument(documentId);

        assertThat(document.getStatus()).isEqualTo(DocumentStatus.FAILED);
        assertThat(document.getFailureReason()).isEqualTo("Failed to generate embeddings for document.");
        verify(documentRepository).saveAndFlush(document);
    }

    @Test
    void ingestDocumentMarksScannedPdfAsFailedWithStandardReason() {
        var resource = new ByteArrayResource(new byte[] { 1, 2, 3 });
        when(documentRepository.findById(documentId)).thenReturn(Optional.of(document));
        when(fileStorageService.load(storageKey)).thenReturn(resource);
        when(pdfTextExtractor.extract(resource)).thenReturn(new ExtractedPdf(3, List.of()));

        ingestionService.ingestDocument(documentId);

        assertThat(document.getStatus()).isEqualTo(DocumentStatus.FAILED);
        assertThat(document.getPageCount()).isEqualTo(3);
        assertThat(document.getFailureReason()).isEqualTo("No extractable text (scanned PDF?)");
        verify(documentRepository).saveAndFlush(document);
    }

    @Test
    void ingestDocumentMarksPdfExceedingPageLimitAsFailed() {
        uploadProperties.setMaxPagesPerDocument(2);
        var resource = new ByteArrayResource(new byte[] { 1, 2, 3 });
        when(documentRepository.findById(documentId)).thenReturn(Optional.of(document));
        when(fileStorageService.load(storageKey)).thenReturn(resource);
        when(pdfTextExtractor.extract(resource)).thenReturn(new ExtractedPdf(
                3,
                List.of(new ExtractedPage(1, "text"))));

        ingestionService.ingestDocument(documentId);

        assertThat(document.getStatus()).isEqualTo(DocumentStatus.FAILED);
        assertThat(document.getPageCount()).isEqualTo(3);
        assertThat(document.getFailureReason()).contains("2 pages");
        verify(documentRepository).saveAndFlush(document);
    }

    @Test
    void ingestDocumentMarksFailedWhenExtractionOrStorageThrows() {
        var resource = new ByteArrayResource(new byte[] { 1, 2, 3 });
        when(documentRepository.findById(documentId)).thenReturn(Optional.of(document));
        when(fileStorageService.load(storageKey)).thenReturn(resource);
        when(pdfTextExtractor.extract(resource)).thenThrow(new PdfExtractionException("corrupt"));

        ingestionService.ingestDocument(documentId);

        assertThat(document.getStatus()).isEqualTo(DocumentStatus.FAILED);
        assertThat(document.getFailureReason()).isEqualTo("Unable to read or extract text from PDF.");

        ReflectionTestUtils.setField(document, "status", DocumentStatus.PROCESSING);
        ReflectionTestUtils.setField(document, "failureReason", null);
        when(fileStorageService.load(storageKey)).thenThrow(new StoredFileNotFoundException("missing"));

        ingestionService.ingestDocument(documentId);

        assertThat(document.getStatus()).isEqualTo(DocumentStatus.FAILED);
        assertThat(document.getFailureReason()).isEqualTo("Stored PDF file could not be found.");
    }

    @Test
    void ingestDocumentExitsQuietlyWhenDocumentDeletedOrNotProcessing() {
        when(documentRepository.findById(documentId)).thenReturn(Optional.empty());

        ingestionService.ingestDocument(documentId);

        verify(fileStorageService, never()).load(any());
        verify(pdfTextExtractor, never()).extract(any());
        verify(documentRepository, never()).saveAndFlush(any());
    }
}
