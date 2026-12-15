package com.aman.docqa.ingestion;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.aman.docqa.config.AsyncConfig;
import com.aman.docqa.document.Document;
import com.aman.docqa.document.DocumentRepository;
import com.aman.docqa.document.DocumentStatus;
import com.aman.docqa.document.DocumentUploadProperties;
import com.aman.docqa.document.storage.FileStorageService;
import com.aman.docqa.document.storage.StoredFileNotFoundException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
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
    private static final String EMBEDDING_FAILURE_REASON = "Failed to generate embeddings for document.";
    private static final String MISSING_FILE_FAILURE_REASON = "Stored PDF file could not be found.";
    private static final String UNEXPECTED_FAILURE_REASON = "Unexpected error while processing document.";

    private static final Logger LOGGER = LoggerFactory.getLogger(IngestionService.class);

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository documentChunkRepository;
    private final FileStorageService fileStorageService;
    private final PdfTextExtractor pdfTextExtractor;
    private final Chunker chunker;
    private final EmbeddingGateway embeddingGateway;
    private final DocumentUploadProperties uploadProperties;
    private final TransactionOperations transactionOperations;

    public IngestionService(
            DocumentRepository documentRepository,
            DocumentChunkRepository documentChunkRepository,
            FileStorageService fileStorageService,
            PdfTextExtractor pdfTextExtractor,
            Chunker chunker,
            EmbeddingGateway embeddingGateway,
            DocumentUploadProperties uploadProperties,
            TransactionOperations transactionOperations) {
        this.documentRepository = documentRepository;
        this.documentChunkRepository = documentChunkRepository;
        this.fileStorageService = fileStorageService;
        this.pdfTextExtractor = pdfTextExtractor;
        this.chunker = chunker;
        this.embeddingGateway = embeddingGateway;
        this.uploadProperties = uploadProperties;
        this.transactionOperations = transactionOperations;
    }

    @Async(AsyncConfig.INGESTION_EXECUTOR)
    public void ingestDocument(UUID documentId) {
        var target = loadProcessingTarget(documentId);
        if (target == null) {
            return;
        }

        var ingestionStartNanos = System.nanoTime();
        try {
            var extractStartNanos = System.nanoTime();
            var resource = fileStorageService.load(target.storageKey());
            var extracted = pdfTextExtractor.extract(resource);
            var extractDurationMs = (System.nanoTime() - extractStartNanos) / 1_000_000L;

            LOGGER.info("event=pdf_text_extracted userId={} docId={} pages={} nonEmptyPages={} durationMs={}",
                    target.userId(), documentId, extracted.pageCount(), extracted.pages().size(), extractDurationMs);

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

            var chunkTexts = chunks.stream().map(TextChunk::content).toList();
            var embeddings = embeddingGateway.embedDocuments(chunkTexts);

            persistChunksAndMarkReady(
                    target.userId(),
                    documentId,
                    extracted.pageCount(),
                    chunks,
                    embeddings,
                    ingestionStartNanos);
        }
        catch (StoredFileNotFoundException exception) {
            LOGGER.warn("event=ingestion_file_missing userId={} docId={}", target.userId(), documentId);
            markFailed(target.userId(), documentId, null, MISSING_FILE_FAILURE_REASON);
        }
        catch (PdfExtractionException exception) {
            LOGGER.warn("event=pdf_extraction_failed userId={} docId={}", target.userId(), documentId, exception);
            markFailed(target.userId(), documentId, null, EXTRACTION_FAILURE_REASON);
        }
        catch (EmbeddingException exception) {
            LOGGER.warn("event=embedding_failed userId={} docId={}", target.userId(), documentId, exception);
            markFailed(target.userId(), documentId, null, EMBEDDING_FAILURE_REASON);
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

    private void persistChunksAndMarkReady(
            UUID userId,
            UUID documentId,
            int pageCount,
            List<TextChunk> chunks,
            List<float[]> embeddings,
            long ingestionStartNanos) {
        if (chunks.size() != embeddings.size()) {
            throw new IllegalStateException(
                    "Chunk count (" + chunks.size() + ") does not match embedding count (" + embeddings.size() + ").");
        }

        try {
            transactionOperations.executeWithoutResult(status -> {
                var document = documentRepository.findById(documentId)
                        .filter(found -> found.getStatus() == DocumentStatus.PROCESSING)
                        .orElse(null);
                if (document == null) {
                    return;
                }

                var chunkEntities = toChunkEntities(document, chunks, embeddings);
                documentChunkRepository.saveAllAndFlush(chunkEntities);
                document.markReady(pageCount);
                document.getUser().incrementDocumentsVersion();
                documentRepository.saveAndFlush(document);

                var totalDurationMs = (System.nanoTime() - ingestionStartNanos) / 1_000_000L;
                LOGGER.info("event=document_ready userId={} docId={} status=READY pages={} chunks={} durationMs={}",
                        userId, documentId, pageCount, chunkEntities.size(), totalDurationMs);
            });
        }
        catch (DataIntegrityViolationException exception) {
            if (!documentRepository.existsById(documentId)) {
                LOGGER.info("event=ingestion_aborted_document_deleted userId={} docId={}", userId, documentId);
                return;
            }
            throw exception;
        }
    }

    private List<DocumentChunk> toChunkEntities(
            Document document,
            List<TextChunk> chunks,
            List<float[]> embeddings) {
        var entities = new ArrayList<DocumentChunk>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            var chunk = chunks.get(i);
            entities.add(new DocumentChunk(
                    document,
                    document.getUser(),
                    chunk.chunkIndex(),
                    chunk.pageNumber(),
                    chunk.content(),
                    embeddings.get(i)));
        }
        return entities;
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
