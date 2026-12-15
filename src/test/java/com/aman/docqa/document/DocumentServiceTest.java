package com.aman.docqa.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aman.docqa.common.error.ServiceBusyException;
import com.aman.docqa.document.storage.FileStorageException;
import com.aman.docqa.document.storage.FileStorageService;
import com.aman.docqa.ingestion.IngestionService;
import com.aman.docqa.user.User;
import com.aman.docqa.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private DocumentUploadValidator uploadValidator;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private IngestionService ingestionService;

    private DocumentService documentService;
    private UUID userId;
    private User user;

    @BeforeEach
    void setUp() {
        documentService = new DocumentService(
                documentRepository,
                userRepository,
                uploadValidator,
                fileStorageService,
                ingestionService,
                TransactionOperations.withoutTransaction());
        userId = UUID.randomUUID();
        user = new User("student@example.com", "hashed-password");
        ReflectionTestUtils.setField(user, "id", userId);
    }

    @Test
    void createValidatesStoresFileAndPersistsProcessingDocument() {
        var file = new MockMultipartFile(
                "file",
                "../../folder\\os-notes.pdf",
                "application/pdf",
                "%PDF-1.7\nhello".getBytes());
        var storageKey = UUID.randomUUID().toString();
        var contentHash = "a".repeat(64);
        var docId = UUID.randomUUID();

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(uploadValidator.validate(userId, file)).thenReturn(new ValidatedDocumentUpload(14L, contentHash));
        when(fileStorageService.store(any(InputStream.class))).thenReturn(storageKey);
        when(documentRepository.saveAndFlush(any(Document.class))).thenAnswer(invocation -> {
            Document doc = invocation.getArgument(0);
            ReflectionTestUtils.setField(doc, "id", docId);
            return doc;
        });

        var created = documentService.create(userId, file);

        assertThat(created.getId()).isEqualTo(docId);
        assertThat(created.getUser()).isSameAs(user);
        assertThat(created.getOriginalName()).isEqualTo("os-notes.pdf");
        assertThat(created.getStorageKey()).isEqualTo(storageKey);
        assertThat(created.getContentHash()).isEqualTo(contentHash);
        assertThat(created.getSizeBytes()).isEqualTo(14L);
        assertThat(created.getStatus()).isEqualTo(DocumentStatus.PROCESSING);
        verify(ingestionService).ingestDocument(docId);
    }

    @Test
    void createRollsBackDocumentAndFileAndThrowsServiceBusyWhenQueueFull() {
        var file = new MockMultipartFile("file", "notes.pdf", "application/pdf", "%PDF-1.7".getBytes());
        var storageKey = UUID.randomUUID().toString();
        var contentHash = "d".repeat(64);
        var docId = UUID.randomUUID();

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(uploadValidator.validate(userId, file)).thenReturn(new ValidatedDocumentUpload(8L, contentHash));
        when(fileStorageService.store(any(InputStream.class))).thenReturn(storageKey);
        when(documentRepository.saveAndFlush(any(Document.class))).thenAnswer(invocation -> {
            Document doc = invocation.getArgument(0);
            ReflectionTestUtils.setField(doc, "id", docId);
            return doc;
        });
        doThrow(new TaskRejectedException("queue full")).when(ingestionService).ingestDocument(docId);

        assertThatThrownBy(() -> documentService.create(userId, file))
                .isInstanceOf(ServiceBusyException.class);

        verify(documentRepository).deleteByIdAndUser_Id(docId, userId);
        verify(fileStorageService).delete(storageKey);
    }

    @Test
    void createRollsBackStoredFileAndThrowsDuplicateWhenUniqueConstraintRaces() {
        var file = new MockMultipartFile("file", "notes.pdf", "application/pdf", "%PDF-1.7".getBytes());
        var storageKey = UUID.randomUUID().toString();
        var contentHash = "b".repeat(64);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(uploadValidator.validate(userId, file)).thenReturn(new ValidatedDocumentUpload(8L, contentHash));
        when(fileStorageService.store(any(InputStream.class))).thenReturn(storageKey);
        when(documentRepository.saveAndFlush(any(Document.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate"));
        when(documentRepository.existsByUser_IdAndContentHash(userId, contentHash)).thenReturn(true);

        assertThatThrownBy(() -> documentService.create(userId, file))
                .isInstanceOf(DocumentUploadValidationException.class)
                .extracting(exception -> ((DocumentUploadValidationException) exception).getError())
                .isEqualTo(DocumentUploadValidationError.DUPLICATE_DOCUMENT);

        verify(fileStorageService).delete(storageKey);
    }

    @Test
    void listQueriesOwnerDocumentsNewestFirst() {
        var expectedPage = new PageImpl<Document>(List.of());
        var expectedPageable = PageRequest.of(1, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
        when(documentRepository.findAllByUser_Id(userId, expectedPageable)).thenReturn(expectedPage);

        var result = documentService.list(userId, 1, 10);

        assertThat(result).isSameAs(expectedPage);
        verify(documentRepository).findAllByUser_Id(userId, expectedPageable);
    }

    @Test
    void getThrowsNotFoundWhenMissingOrOwnedByAnotherUser() {
        var docId = UUID.randomUUID();
        when(documentRepository.findByIdAndUser_Id(docId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentService.get(userId, docId))
                .isInstanceOf(DocumentNotFoundException.class);
    }

    @Test
    void deleteRemovesOwnedDocumentIncrementsDocumentsVersionAndDeletesStoredFile() {
        var docId = UUID.randomUUID();
        var storageKey = UUID.randomUUID().toString();
        var document = new Document(user, "notes.pdf", storageKey, "c".repeat(64), 100L);
        ReflectionTestUtils.setField(document, "id", docId);
        when(documentRepository.findByIdAndUser_Id(docId, userId)).thenReturn(Optional.of(document));
        when(fileStorageService.delete(storageKey)).thenReturn(true);

        documentService.delete(userId, docId);

        verify(documentRepository).delete(document);
        verify(fileStorageService).delete(storageKey);
        assertThat(user.getDocumentsVersion()).isEqualTo(1L);
    }

    @Test
    void deleteDefersFileRemovalUntilAfterCommitAndSwallowsOrphanDeletionFailure() {
        var docId = UUID.randomUUID();
        var storageKey = UUID.randomUUID().toString();
        var document = new Document(user, "notes.pdf", storageKey, "e".repeat(64), 100L);
        ReflectionTestUtils.setField(document, "id", docId);
        when(documentRepository.findByIdAndUser_Id(docId, userId)).thenReturn(Optional.of(document));
        when(fileStorageService.delete(storageKey)).thenThrow(new FileStorageException("disk error"));

        TransactionSynchronizationManager.initSynchronization();
        try {
            documentService.delete(userId, docId);
            verify(fileStorageService, never()).delete(storageKey);

            for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                synchronization.afterCommit();
            }
            verify(fileStorageService).delete(storageKey);
        }
        finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void deleteThrowsNotFoundWithoutDeletingForeignOrMissingDocument() {
        var docId = UUID.randomUUID();
        when(documentRepository.findByIdAndUser_Id(docId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentService.delete(userId, docId))
                .isInstanceOf(DocumentNotFoundException.class);

        verify(documentRepository, never()).delete(any());
    }
}
