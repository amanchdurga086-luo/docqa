package com.aman.docqa.ingestion;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

/**
 * Splits extracted PDF pages into chunks without ever crossing page boundaries,
 * preserving 1-based page metadata and sequential 0-based document chunk indexes.
 */
@Component
public class Chunker {

    private final int maxChars;
    private final int overlapChars;

    public Chunker(ChunkingProperties properties) {
        if (properties == null) {
            throw new IllegalArgumentException("ChunkingProperties must not be null.");
        }
        if (properties.getMaxChars() < 1) {
            throw new IllegalArgumentException("maxChars must be >= 1.");
        }
        if (properties.getOverlapChars() < 0) {
            throw new IllegalArgumentException("overlapChars must be >= 0.");
        }
        if (properties.getOverlapChars() >= properties.getMaxChars()) {
            throw new IllegalArgumentException("overlapChars must be smaller than maxChars.");
        }
        this.maxChars = properties.getMaxChars();
        this.overlapChars = properties.getOverlapChars();
    }

    public List<TextChunk> chunk(ExtractedPdf extractedPdf) {
        if (extractedPdf == null) {
            throw new IllegalArgumentException("extractedPdf must not be null.");
        }

        List<TextChunk> chunks = new ArrayList<>();
        int nextChunkIndex = 0;

        for (var page : extractedPdf.pages()) {
            if (page == null || page.text() == null || page.text().isBlank()) {
                continue;
            }
            nextChunkIndex = chunkPage(page.pageNumber(), page.text().trim(), nextChunkIndex, chunks);
        }

        return List.copyOf(chunks);
    }

    private int chunkPage(int pageNumber, String text, int startChunkIndex, List<TextChunk> sink) {
        int chunkIndex = startChunkIndex;
        int start = 0;

        while (start < text.length()) {
            while (start < text.length() && Character.isWhitespace(text.charAt(start))) {
                start++;
            }
            if (start >= text.length()) {
                break;
            }

            int maxEnd = Math.min(start + maxChars, text.length());
            int end = maxEnd == text.length() ? maxEnd : findBreakIndex(text, start, maxEnd);

            String content = text.substring(start, end).trim();
            if (!content.isEmpty()) {
                sink.add(new TextChunk(chunkIndex++, pageNumber, content));
            }

            if (end >= text.length()) {
                break;
            }

            start = nextStartIndex(text, start, end);
        }

        return chunkIndex;
    }

    private int findBreakIndex(String text, int start, int maxEnd) {
        int minBreak = start + Math.max(1, (maxEnd - start) / 2);

        int paragraphBreak = text.lastIndexOf("\n\n", maxEnd - 1);
        if (paragraphBreak >= minBreak) {
            return paragraphBreak;
        }

        int lineBreak = text.lastIndexOf('\n', maxEnd - 1);
        if (lineBreak >= minBreak) {
            return lineBreak;
        }

        int sentenceBreak = findLastSentenceBreak(text, minBreak, maxEnd);
        if (sentenceBreak > minBreak) {
            return sentenceBreak;
        }

        for (int index = maxEnd; index > minBreak; index--) {
            if (Character.isWhitespace(text.charAt(index - 1))) {
                return index - 1;
            }
        }

        return maxEnd;
    }

    private int findLastSentenceBreak(String text, int minBreak, int maxEnd) {
        for (int index = maxEnd - 1; index > minBreak; index--) {
            char current = text.charAt(index - 1);
            if ((current == '.' || current == '!' || current == '?')
                    && Character.isWhitespace(text.charAt(index))) {
                return index;
            }
        }
        return -1;
    }

    private int nextStartIndex(String text, int previousStart, int previousEnd) {
        if (overlapChars == 0) {
            return previousEnd;
        }

        int rawNext = Math.max(previousStart + 1, previousEnd - overlapChars);
        if (rawNext > previousStart && Character.isWhitespace(text.charAt(rawNext - 1))) {
            return rawNext;
        }

        // Advance past a partial leading word so overlapping chunks start on a clean word boundary.
        int cursor = rawNext;
        while (cursor < previousEnd && !Character.isWhitespace(text.charAt(cursor))) {
            cursor++;
        }
        while (cursor < previousEnd && Character.isWhitespace(text.charAt(cursor))) {
            cursor++;
        }

        return cursor < previousEnd ? cursor : rawNext;
    }
}
