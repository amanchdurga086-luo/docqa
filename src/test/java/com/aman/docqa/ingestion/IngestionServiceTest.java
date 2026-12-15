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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class IngestionServiceTest {

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private PdfTextExtractor pdfTextExtractor;

    private DocumentUploadProperties uploadProperties;
    private IngestionService ingestionService;

    private UUID userId;
    private UUID documentId;
    private String storageKey;
    private Document document;

    @BeforeEach
    void setUp() {
        uploadProperties = new DocumentUploadProperties();
        ingestionService = new IngestionService(
                documentRepository,
                fileStorageService,
                pdfTextExtractor,
                new Chunker(new ChunkingProperties()),
                uploadProperties,
                TransactionOperations.withoutTransaction());

        userId = UUID.randomUUID();
        documentId = UUID.randomUUID();
        storageKey = UUID.randomUUID().toString();

        var user = new User("student@example.com", "hashed-password");
        ReflectionTestUtils.setField(user, "id", userId);
        document = new Document(user, "notes.pdf", storageKey, "a".repeat(64), 1024L);
        ReflectionTestUtils.setField(document, "id", documentId);
    }

    @Test
    void ingestDocumentExtractsPagesAndRecordsPageCount() {
        var resource = new ByteArrayResource(new byte[] { 1, 2, 3 });
        when(documentRepository.findById(documentId)).thenReturn(Optional.of(document));
        when(fileStorageService.load(storageKey)).thenReturn(resource);
        when(pdfTextExtractor.extract(resource)).thenReturn(new ExtractedPdf(
                2,
                List.of(new ExtractedPage(1, "Page 1 text"), new ExtractedPage(2, "Page 2 text"))));

        ingestionService.ingestDocument(documentId);

        assertThat(document.getPageCount()).isEqualTo(2);
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.PROCESSING);
        assertThat(document.getFailureReason()).isNull();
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
