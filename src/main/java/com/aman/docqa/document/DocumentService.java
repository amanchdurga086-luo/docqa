package com.aman.docqa.document;

import java.io.IOException;
import java.util.UUID;

import com.aman.docqa.common.error.ServiceBusyException;
import com.aman.docqa.document.storage.FileStorageService;
import com.aman.docqa.ingestion.IngestionService;
import com.aman.docqa.user.User;
import com.aman.docqa.user.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * Manages owner-scoped document lifecycle operations: upload registration, listing, lookup, and deletion.
 */
@Service
public class DocumentService {

    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentService.class);
    private static final int MAX_ORIGINAL_NAME_LENGTH = 255;
    private static final String DEFAULT_FILENAME = "document.pdf";
    private static final String PDF_EXTENSION = ".pdf";

    private final DocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final DocumentUploadValidator uploadValidator;
    private final FileStorageService fileStorageService;
    private final IngestionService ingestionService;
    private final TransactionOperations transactionOperations;

    public DocumentService(
            DocumentRepository documentRepository,
            UserRepository userRepository,
            DocumentUploadValidator uploadValidator,
            FileStorageService fileStorageService,
            IngestionService ingestionService,
            TransactionOperations transactionOperations) {
        this.documentRepository = documentRepository;
        this.userRepository = userRepository;
        this.uploadValidator = uploadValidator;
        this.fileStorageService = fileStorageService;
        this.ingestionService = ingestionService;
        this.transactionOperations = transactionOperations;
    }

    public Document create(UUID userId, MultipartFile file) {
        var user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("Authenticated user not found: " + userId));
        var validated = uploadValidator.validate(userId, file);
        var storageKey = storeUploadedFile(file);
        var originalName = sanitizeOriginalName(file.getOriginalFilename());

        var saved = persistDocument(user, originalName, storageKey, validated);
        dispatchIngestion(userId, saved.getId(), storageKey);

        LOGGER.info("event=document_upload_accepted userId={} docId={} sizeBytes={}",
                userId, saved.getId(), saved.getSizeBytes());
        return saved;
    }

    @Transactional(readOnly = true)
    public Page<Document> list(UUID userId, int page, int size) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return documentRepository.findAllByUser_Id(userId, pageable);
    }

    @Transactional(readOnly = true)
    public Document get(UUID userId, UUID documentId) {
        return documentRepository.findByIdAndUser_Id(documentId, userId)
                .orElseThrow(() -> new DocumentNotFoundException(documentId));
    }

    @Transactional
    public void delete(UUID userId, UUID documentId) {
        var document = documentRepository.findByIdAndUser_Id(documentId, userId)
                .orElseThrow(() -> new DocumentNotFoundException(documentId));
        var storageKey = document.getStorageKey();
        documentRepository.delete(document);
        document.getUser().incrementDocumentsVersion();
        schedulePostCommitFileDeletion(userId, documentId, storageKey);
        LOGGER.info("event=document_deleted userId={} docId={}", userId, documentId);
    }

    private void schedulePostCommitFileDeletion(UUID userId, UUID documentId, String storageKey) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deleteStoredFileAfterCommit(userId, documentId, storageKey);
                }
            });
        }
        else {
            deleteStoredFileAfterCommit(userId, documentId, storageKey);
        }
    }

    private void deleteStoredFileAfterCommit(UUID userId, UUID documentId, String storageKey) {
        try {
            if (!fileStorageService.delete(storageKey)) {
                LOGGER.warn("event=deleted_document_file_missing userId={} docId={} storageKey={}",
                        userId, documentId, storageKey);
            }
        }
        catch (RuntimeException exception) {
            LOGGER.warn("event=orphan_file_detected userId={} docId={} storageKey={}",
                    userId, documentId, storageKey, exception);
        }
    }

    private Document persistDocument(
            User user,
            String originalName,
            String storageKey,
            ValidatedDocumentUpload validated) {
        var document = new Document(user, originalName, storageKey, validated.contentHash(), validated.sizeBytes());
        try {
            // Commit the document row before dispatching @Async work so the worker always sees it.
            return transactionOperations.execute(status -> documentRepository.saveAndFlush(document));
        }
        catch (DataIntegrityViolationException exception) {
            rollbackStoredFile(storageKey, user.getId());
            if (documentRepository.existsByUser_IdAndContentHash(user.getId(), validated.contentHash())) {
                throw new DocumentUploadValidationException(DocumentUploadValidationError.DUPLICATE_DOCUMENT);
            }
            throw exception;
        }
        catch (RuntimeException exception) {
            rollbackStoredFile(storageKey, user.getId());
            throw exception;
        }
    }

    private void dispatchIngestion(UUID userId, UUID documentId, String storageKey) {
        try {
            ingestionService.ingestDocument(documentId);
        }
        catch (TaskRejectedException exception) {
            rollbackRejectedUpload(documentId, storageKey, userId);
            throw new ServiceBusyException("Document processing queue is full.", exception);
        }
    }

    private void rollbackRejectedUpload(UUID documentId, String storageKey, UUID userId) {
        try {
            transactionOperations.executeWithoutResult(
                    status -> documentRepository.deleteByIdAndUser_Id(documentId, userId));
        }
        catch (RuntimeException exception) {
            LOGGER.warn("event=upload_rollback_db_delete_failed userId={} docId={}",
                    userId, documentId, exception);
        }
        rollbackStoredFile(storageKey, userId);
        LOGGER.warn("event=document_upload_rejected reason=service_busy userId={} docId={}", userId, documentId);
    }

    private String storeUploadedFile(MultipartFile file) {
        try (var inputStream = file.getInputStream()) {
            return fileStorageService.store(inputStream);
        }
        catch (IOException exception) {
            throw new IllegalStateException("Unable to read uploaded file.", exception);
        }
    }

    private void rollbackStoredFile(String storageKey, UUID userId) {
        try {
            fileStorageService.delete(storageKey);
        }
        catch (RuntimeException exception) {
            LOGGER.warn("event=upload_rollback_file_delete_failed userId={} storageKey={}",
                    userId, storageKey, exception);
        }
    }

    private String sanitizeOriginalName(String rawFilename) {
        if (rawFilename == null) {
            return DEFAULT_FILENAME;
        }
        var lastSlash = Math.max(rawFilename.lastIndexOf('/'), rawFilename.lastIndexOf('\\'));
        var filename = (lastSlash >= 0 ? rawFilename.substring(lastSlash + 1) : rawFilename).trim();
        if (filename.isEmpty()) {
            return DEFAULT_FILENAME;
        }
        if (filename.length() <= MAX_ORIGINAL_NAME_LENGTH) {
            return filename;
        }
        if (filename.toLowerCase().endsWith(PDF_EXTENSION)) {
            return filename.substring(0, MAX_ORIGINAL_NAME_LENGTH - PDF_EXTENSION.length()) + PDF_EXTENSION;
        }
        return filename.substring(0, MAX_ORIGINAL_NAME_LENGTH);
    }
}
