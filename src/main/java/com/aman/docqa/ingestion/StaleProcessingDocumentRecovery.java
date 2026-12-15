package com.aman.docqa.ingestion;

import java.time.Clock;
import java.time.Instant;

import com.aman.docqa.document.DocumentRepository;
import com.aman.docqa.document.DocumentStatus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Marks stale PROCESSING documents left behind by an unexpected shutdown as FAILED on startup.
 */
@Component
public class StaleProcessingDocumentRecovery {

    static final String STALE_FAILURE_REASON = "Processing timed out after server restart. Please re-upload.";

    private static final Logger LOGGER = LoggerFactory.getLogger(StaleProcessingDocumentRecovery.class);

    private final DocumentRepository documentRepository;
    private final IngestionRecoveryProperties properties;
    private final TransactionOperations transactionOperations;
    private final Clock clock;

    @Autowired
    public StaleProcessingDocumentRecovery(
            DocumentRepository documentRepository,
            IngestionRecoveryProperties properties,
            TransactionOperations transactionOperations) {
        this(documentRepository, properties, transactionOperations, Clock.systemUTC());
    }

    StaleProcessingDocumentRecovery(
            DocumentRepository documentRepository,
            IngestionRecoveryProperties properties,
            TransactionOperations transactionOperations,
            Clock clock) {
        this.documentRepository = documentRepository;
        this.properties = properties;
        this.transactionOperations = transactionOperations;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public int recoverStaleDocuments() {
        var timeout = properties.getStaleTimeout();
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("staleTimeout must be positive.");
        }

        Instant now = clock.instant();
        Instant cutoff = now.minus(timeout);

        Integer recovered = transactionOperations.execute(status ->
                documentRepository.markStaleProcessingAsFailed(
                        DocumentStatus.PROCESSING,
                        DocumentStatus.FAILED,
                        STALE_FAILURE_REASON,
                        cutoff,
                        now));
        int count = recovered != null ? recovered : 0;

        if (count > 0) {
            LOGGER.warn("event=stale_processing_documents_recovered count={} cutoff={}", count, cutoff);
        }
        else {
            LOGGER.info("event=stale_processing_recovery_complete count=0 cutoff={}", cutoff);
        }
        return count;
    }
}
