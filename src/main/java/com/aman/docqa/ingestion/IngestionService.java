package com.aman.docqa.ingestion;

import java.util.UUID;

import com.aman.docqa.config.AsyncConfig;
import com.aman.docqa.document.DocumentRepository;
import com.aman.docqa.document.DocumentStatus;
import com.aman.docqa.document.DocumentUploadProperties;
import com.aman.docqa.document.storage.FileStorageService;
import com.aman.docqa.document.storage.StoredFileNotFoundException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Runs background document ingestion on the bounded ingestion executor.
 */
@Service
public class IngestionService {

    static final String SCANNED_PDF_FAILURE_REASON = "No extractable text (scanned PDF?)";
    private static final String EXTRACTION_FAILURE_REASON = "Unable to read or extract text from PDF.";
    private static final String MISSING_FILE_FAILURE_REASON = "Stored PDF file could not be found.";
    private static final String UNEXPECTED_FAILURE_REASON = "Unexpected error while processing document.";

    private static final Logger LOGGER = LoggerFactory.getLogger(IngestionService.class);

    private final DocumentRepository documentRepository;
    private final FileStorageService fileStorageService;
    private final PdfTextExtractor pdfTextExtractor;
    private final Chunker chunker;
    private final DocumentUploadProperties uploadProperties;
    private final TransactionOperations transactionOperations;

    public IngestionService(
            DocumentRepository documentRepository,
            FileStorageService fileStorageService,
            PdfTextExtractor pdfTextExtractor,
            Chunker chunker,
            DocumentUploadProperties uploadProperties,
            TransactionOperations transactionOperations) {
        this.documentRepository = documentRepository;
        this.fileStorageService = fileStorageService;
        this.pdfTextExtractor = pdfTextExtractor;
        this.chunker = chunker;
        this.uploadProperties = uploadProperties;
        this.transactionOperations = transactionOperations;
    }

    @Async(AsyncConfig.INGESTION_EXECUTOR)
    public void ingestDocument(UUID documentId) {
        var target = loadProcessingTarget(documentId);
        if (target == null) {
            return;
        }

        try {
            var startNanos = System.nanoTime();
            var resource = fileStorageService.load(target.storageKey());
            var extracted = pdfTextExtractor.extract(resource);
            var durationMs = (System.nanoTime() - startNanos) / 1_000_000L;

            LOGGER.info("event=pdf_text_extracted userId={} docId={} pages={} nonEmptyPages={} durationMs={}",
                    target.userId(), documentId, extracted.pageCount(), extracted.pages().size(), durationMs);

            if (extracted.pageCount() > uploadProperties.getMaxPagesPerDocument()) {
                var reason = "Document exceeds the maximum limit of "
                        + uploadProperties.getMaxPagesPerDocument() + " pages.";
                markFailed(target.userId(), documentId, extracted.pageCount(), reason);
                return;
            }

            if (extracted.pageCount() <= 0 || extracted.pages().isEmpty()) {
                markFailed(target.userId(), documentId, extracted.pageCount(), SCANNED_PDF_FAILURE_REASON);
                return;
            }

            var chunks = chunker.chunk(extracted);
            if (chunks.isEmpty()) {
                markFailed(target.userId(), documentId, extracted.pageCount(), SCANNED_PDF_FAILURE_REASON);
                return;
            }

            LOGGER.info("event=pdf_chunked userId={} docId={} pages={} chunks={}",
                    target.userId(), documentId, extracted.pageCount(), chunks.size());

            // Batched embedding generation and transactional READY persistence follow in subsequent phases.
            recordExtractedPageCount(documentId, extracted.pageCount());
        }
        catch (StoredFileNotFoundException exception) {
            LOGGER.warn("event=ingestion_file_missing userId={} docId={}", target.userId(), documentId);
            markFailed(target.userId(), documentId, null, MISSING_FILE_FAILURE_REASON);
        }
        catch (PdfExtractionException exception) {
            LOGGER.warn("event=pdf_extraction_failed userId={} docId={}", target.userId(), documentId, exception);
            markFailed(target.userId(), documentId, null, EXTRACTION_FAILURE_REASON);
        }
        catch (RuntimeException exception) {
            LOGGER.error("event=ingestion_unexpected_error userId={} docId={}", target.userId(), documentId, exception);
            markFailed(target.userId(), documentId, null, UNEXPECTED_FAILURE_REASON);
        }
    }

    private ProcessingTarget loadProcessingTarget(UUID documentId) {
        return transactionOperations.execute(status -> documentRepository.findById(documentId)
                .filter(document -> document.getStatus() == DocumentStatus.PROCESSING)
                .map(document -> new ProcessingTarget(document.getUser().getId(), document.getStorageKey()))
                .orElse(null));
    }

    private void recordExtractedPageCount(UUID documentId, int pageCount) {
        transactionOperations.executeWithoutResult(status -> documentRepository.findById(documentId)
                .filter(document -> document.getStatus() == DocumentStatus.PROCESSING)
                .ifPresent(document -> {
                    document.updatePageCount(pageCount);
                    documentRepository.saveAndFlush(document);
                }));
    }

    private void markFailed(UUID userId, UUID documentId, Integer pageCount, String reason) {
        transactionOperations.executeWithoutResult(status -> documentRepository.findById(documentId)
                .filter(document -> document.getStatus() == DocumentStatus.PROCESSING)
                .ifPresent(document -> {
                    document.markFailed(pageCount, reason);
                    documentRepository.saveAndFlush(document);
                    LOGGER.warn("event=document_failed userId={} docId={} status=FAILED pages={} reason=\"{}\"",
                            userId, documentId, pageCount, document.getFailureReason());
                }));
    }

    private record ProcessingTarget(UUID userId, String storageKey) {
    }
}
