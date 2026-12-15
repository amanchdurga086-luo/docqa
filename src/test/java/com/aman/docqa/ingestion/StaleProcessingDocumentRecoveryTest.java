package com.aman.docqa.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import com.aman.docqa.document.DocumentRepository;
import com.aman.docqa.document.DocumentStatus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class StaleProcessingDocumentRecoveryTest {

    @Mock
    private DocumentRepository documentRepository;

    @Test
    void marksProcessingDocumentsOlderThanTimeoutAsFailed() {
        var now = Instant.parse("2026-12-15T12:00:00Z");
        var properties = new IngestionRecoveryProperties();
        properties.setStaleTimeout(Duration.ofMinutes(10));
        var recovery = new StaleProcessingDocumentRecovery(
                documentRepository,
                properties,
                TransactionOperations.withoutTransaction(),
                Clock.fixed(now, ZoneOffset.UTC));

        var expectedCutoff = Instant.parse("2026-12-15T11:50:00Z");
        when(documentRepository.markStaleProcessingAsFailed(
                DocumentStatus.PROCESSING,
                DocumentStatus.FAILED,
                StaleProcessingDocumentRecovery.STALE_FAILURE_REASON,
                expectedCutoff,
                now)).thenReturn(3);

        int count = recovery.recoverStaleDocuments();

        assertThat(count).isEqualTo(3);
        verify(documentRepository).markStaleProcessingAsFailed(
                DocumentStatus.PROCESSING,
                DocumentStatus.FAILED,
                StaleProcessingDocumentRecovery.STALE_FAILURE_REASON,
                expectedCutoff,
                now);
    }

    @Test
    void rejectsNonPositiveStaleTimeout() {
        var properties = new IngestionRecoveryProperties();
        properties.setStaleTimeout(Duration.ZERO);
        var recovery = new StaleProcessingDocumentRecovery(
                documentRepository,
                properties,
                TransactionOperations.withoutTransaction(),
                Clock.systemUTC());

        assertThatThrownBy(recovery::recoverStaleDocuments)
                .isInstanceOf(IllegalArgumentException.class);
    }
}
