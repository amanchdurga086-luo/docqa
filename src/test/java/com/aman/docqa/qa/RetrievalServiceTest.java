package com.aman.docqa.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.aman.docqa.document.DocumentRepository;
import com.aman.docqa.document.DocumentStatus;
import com.aman.docqa.ingestion.DocumentChunkRepository;
import com.aman.docqa.ingestion.EmbeddingException;
import com.aman.docqa.ingestion.EmbeddingGateway;
import com.aman.docqa.ingestion.RetrievedChunkProjection;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RetrievalServiceTest {

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private DocumentChunkRepository documentChunkRepository;

    @Mock
    private EmbeddingGateway embeddingGateway;

    private QaProperties qaProperties;
    private RetrievalService retrievalService;
    private UUID userId;

    @BeforeEach
    void setUp() {
        qaProperties = new QaProperties();
        qaProperties.setTopK(5);
        qaProperties.setSimilarityThreshold(0.5);
        retrievalService = new RetrievalService(
                documentRepository,
                documentChunkRepository,
                embeddingGateway,
                qaProperties);
        userId = UUID.randomUUID();
    }

    @Test
    void returnsEmptyWithoutEmbeddingWhenUserHasNoReadyDocuments() {
        when(documentRepository.existsByUser_IdAndStatus(userId, DocumentStatus.READY)).thenReturn(false);

        var result = retrievalService.retrieve(userId, "What is a process?");

        assertThat(result).isEmpty();
        verify(embeddingGateway, never()).embedQuery(anyString());
        verify(documentChunkRepository, never()).findTopSimilarChunks(any(), anyString(), anyInt());
    }

    @Test
    void embedsQuestionQueriesUserScopedReadyChunksAndFiltersByThreshold() {
        var docId = UUID.randomUUID();
        var highMatch = projection(UUID.randomUUID(), docId, "os.pdf", 4, "A process has its own memory.", 0.82);
        var lowMatch = projection(UUID.randomUUID(), docId, "os.pdf", 9, "Unrelated topic.", 0.41);

        when(documentRepository.existsByUser_IdAndStatus(userId, DocumentStatus.READY)).thenReturn(true);
        when(embeddingGateway.embedQuery("What is a process?")).thenReturn(new float[] { 0.1f, 0.2f, 0.3f });
        when(documentChunkRepository.findTopSimilarChunks(userId, "[0.1,0.2,0.3]", 5))
                .thenReturn(List.of(highMatch, lowMatch));

        var result = retrievalService.retrieve(userId, "What is a process?");

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().documentId()).isEqualTo(docId);
        assertThat(result.getFirst().filename()).isEqualTo("os.pdf");
        assertThat(result.getFirst().pageNumber()).isEqualTo(4);
        assertThat(result.getFirst().similarity()).isEqualTo(0.82);
    }

    @Test
    void wrapsEmbeddingFailureAsLlmUnavailableException() {
        when(documentRepository.existsByUser_IdAndStatus(userId, DocumentStatus.READY)).thenReturn(true);
        when(embeddingGateway.embedQuery("What is a thread?"))
                .thenThrow(new EmbeddingException("Gemini timeout"));

        assertThatThrownBy(() -> retrievalService.retrieve(userId, "What is a thread?"))
                .isInstanceOf(LlmUnavailableException.class);
    }

    private RetrievedChunkProjection projection(
            UUID id,
            UUID docId,
            String name,
            int page,
            String content,
            double similarity) {
        return new StubProjection(id, docId, name, page, content, similarity);
    }

    private record StubProjection(
            UUID id,
            UUID documentId,
            String originalName,
            int pageNumber,
            String content,
            double similarity) implements RetrievedChunkProjection {

        @Override
        public UUID getId() {
            return id;
        }

        @Override
        public UUID getDocumentId() {
            return documentId;
        }

        @Override
        public String getOriginalName() {
            return originalName;
        }

        @Override
        public int getPageNumber() {
            return pageNumber;
        }

        @Override
        public String getContent() {
            return content;
        }

        @Override
        public double getSimilarity() {
            return similarity;
        }
    }
}
