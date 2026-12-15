package com.aman.docqa.qa;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.aman.docqa.qa.dto.CitationResponse;
import com.aman.docqa.qa.dto.QuestionResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Orchestrates RAG question answering: retrieval, LLM short-circuiting, prompt generation,
 * and verifiable metadata-based citation mapping.
 */
@Service
public class QaService {

    private static final Logger LOGGER = LoggerFactory.getLogger(QaService.class);
    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+");
    private static final String ELLIPSIS = "...";

    private final RetrievalService retrievalService;
    private final PromptBuilder promptBuilder;
    private final QaLlmGateway qaLlmGateway;
    private final QaProperties qaProperties;

    public QaService(
            RetrievalService retrievalService,
            PromptBuilder promptBuilder,
            QaLlmGateway qaLlmGateway,
            QaProperties qaProperties) {
        this.retrievalService = retrievalService;
        this.promptBuilder = promptBuilder;
        this.qaLlmGateway = qaLlmGateway;
        this.qaProperties = qaProperties;
    }

    public QuestionResponse ask(UUID userId, String rawQuestion) {
        var startNanos = System.nanoTime();
        var question = rawQuestion == null ? "" : rawQuestion.trim();
        var chunks = retrievalService.retrieve(userId, question);

        if (chunks.isEmpty()) {
            var durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            LOGGER.info("event=question_answered userId={} found=false citations=0 llmCalled=false questionLength={} durationMs={}",
                    userId, question.length(), durationMs);
            return QuestionResponse.notFound();
        }

        var prompt = promptBuilder.build(question, chunks);
        var llmAnswer = qaLlmGateway.generateAnswer(prompt);
        if (!llmAnswer.found() || llmAnswer.answer() == null || llmAnswer.answer().isBlank()) {
            var durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            LOGGER.info("event=question_answered userId={} found=false citations=0 llmCalled=true questionLength={} durationMs={}",
                    userId, question.length(), durationMs);
            return QuestionResponse.notFound();
        }

        var citations = mapValidCitations(llmAnswer.sources(), chunks);
        var durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        LOGGER.info("event=question_answered userId={} found=true citations={} llmCalled=true questionLength={} durationMs={}",
                userId, citations.size(), question.length(), durationMs);
        return new QuestionResponse(true, llmAnswer.answer().trim(), citations);
    }

    private List<CitationResponse> mapValidCitations(List<Integer> citedSources, List<RetrievedChunk> chunks) {
        if (citedSources == null || citedSources.isEmpty()) {
            return List.of();
        }

        var uniqueValidIndexes = new LinkedHashSet<Integer>();
        for (var sourceNumber : citedSources) {
            if (sourceNumber != null && sourceNumber >= 1 && sourceNumber <= chunks.size()) {
                uniqueValidIndexes.add(sourceNumber);
            }
        }

        var citations = new ArrayList<CitationResponse>(uniqueValidIndexes.size());
        for (var sourceNumber : uniqueValidIndexes) {
            var chunk = chunks.get(sourceNumber - 1);
            citations.add(new CitationResponse(
                    chunk.documentId(),
                    chunk.filename(),
                    chunk.pageNumber(),
                    toSnippet(chunk.content(), qaProperties.getSnippetMaxLength())));
        }
        return List.copyOf(citations);
    }

    private String toSnippet(String content, int maxLength) {
        if (content == null || content.isBlank()) {
            return "";
        }
        var normalized = WHITESPACE_RUN.matcher(content).replaceAll(" ").trim();
        if (normalized.length() <= maxLength) {
            return normalized;
        }

        int cutoff = Math.max(1, maxLength - ELLIPSIS.length());
        int lastSpace = normalized.lastIndexOf(' ', cutoff);
        int end = lastSpace > cutoff / 2 ? lastSpace : cutoff;
        return normalized.substring(0, end).trim() + ELLIPSIS;
    }
}
