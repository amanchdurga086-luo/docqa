package com.aman.docqa.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.aman.docqa.qa.dto.QuestionResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.prompt.Prompt;

@ExtendWith(MockitoExtension.class)
class QaServiceTest {

    @Mock
    private RetrievalService retrievalService;

    @Mock
    private QaLlmGateway qaLlmGateway;

    private QaProperties qaProperties;
    private QaService qaService;
    private UUID userId;

    @BeforeEach
    void setUp() {
        qaProperties = new QaProperties();
        qaProperties.setSnippetMaxLength(200);
        qaService = new QaService(retrievalService, new PromptBuilder(), qaLlmGateway, qaProperties);
        userId = UUID.randomUUID();
    }

    @Test
    void returnsNotFoundWithoutCallingLlmWhenRetrievalFindsNoRelevantChunks() {
        when(retrievalService.retrieve(userId, "What is deadlock?")).thenReturn(List.of());

        var response = qaService.ask(userId, "  What is deadlock?  ");

        assertThat(response.found()).isFalse();
        assertThat(response.answer()).isEqualTo(QuestionResponse.NOT_FOUND_ANSWER);
        assertThat(response.citations()).isEmpty();
        verify(qaLlmGateway, never()).generateAnswer(any(Prompt.class));
    }

    @Test
    void returnsNotFoundWhenLlmSaysContextIsInsufficient() {
        var chunk = new RetrievedChunk(
                UUID.randomUUID(), UUID.randomUUID(), "notes.pdf", 3, "Unrelated excerpt.", 0.52);
        when(retrievalService.retrieve(userId, "What is deadlock?")).thenReturn(List.of(chunk));
        when(qaLlmGateway.generateAnswer(any(Prompt.class))).thenReturn(new LlmAnswer(false, "", List.of()));

        var response = qaService.ask(userId, "What is deadlock?");

        assertThat(response.found()).isFalse();
        assertThat(response.answer()).isEqualTo(QuestionResponse.NOT_FOUND_ANSWER);
        assertThat(response.citations()).isEmpty();
    }

    @Test
    void mapsValidSourcesToStoredMetadataDropsInvalidNumbersAndTruncatesSnippets() {
        var docId1 = UUID.randomUUID();
        var docId2 = UUID.randomUUID();
        var longContent = "A thread is the smallest unit of CPU execution within a process, "
                + "sharing the process memory space, open files, and system resources while maintaining "
                + "its own program counter, register set, and execution stack for concurrent scheduling.";

        var chunk1 = new RetrievedChunk(UUID.randomUUID(), docId1, "os-notes.pdf", 12, longContent, 0.91);
        var chunk2 = new RetrievedChunk(UUID.randomUUID(), docId2, "kernel.pdf", 4, "Process isolation.", 0.78);

        when(retrievalService.retrieve(userId, "Difference between process and thread?"))
                .thenReturn(List.of(chunk1, chunk2));
        when(qaLlmGateway.generateAnswer(any(Prompt.class)))
                .thenReturn(new LlmAnswer(true, "Threads share memory; processes are isolated.", List.of(1, 99, 0, 1, -2, 2)));

        var response = qaService.ask(userId, "Difference between process and thread?");

        assertThat(response.found()).isTrue();
        assertThat(response.answer()).isEqualTo("Threads share memory; processes are isolated.");
        assertThat(response.citations()).hasSize(2);

        var first = response.citations().get(0);
        assertThat(first.documentId()).isEqualTo(docId1);
        assertThat(first.filename()).isEqualTo("os-notes.pdf");
        assertThat(first.page()).isEqualTo(12);
        assertThat(first.snippet().length()).isLessThanOrEqualTo(200);
        assertThat(first.snippet()).endsWith("...");

        var second = response.citations().get(1);
        assertThat(second.documentId()).isEqualTo(docId2);
        assertThat(second.filename()).isEqualTo("kernel.pdf");
        assertThat(second.page()).isEqualTo(4);
        assertThat(second.snippet()).isEqualTo("Process isolation.");
    }
}
