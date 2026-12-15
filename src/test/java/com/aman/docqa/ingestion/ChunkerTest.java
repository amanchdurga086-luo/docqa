package com.aman.docqa.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class ChunkerTest {

    @Test
    void chunksNeverCrossPageBoundariesAndAssignSequentialIndexes() {
        var properties = new ChunkingProperties();
        properties.setMaxChars(60);
        properties.setOverlapChars(15);
        var chunker = new Chunker(properties);

        var pdf = new ExtractedPdf(3, List.of(
                new ExtractedPage(1, "Page one sentence one. Page one sentence two is long enough to split cleanly."),
                new ExtractedPage(2, "   "),
                new ExtractedPage(3, "Page three stays strictly on page three.")));

        var chunks = chunker.chunk(pdf);

        assertThat(chunks).hasSizeGreaterThanOrEqualTo(3);
        for (int i = 0; i < chunks.size(); i++) {
            assertThat(chunks.get(i).chunkIndex()).isEqualTo(i);
            assertThat(chunks.get(i).content().length()).isLessThanOrEqualTo(60);
        }

        var page1Chunks = chunks.stream().filter(c -> c.pageNumber() == 1).toList();
        var page2Chunks = chunks.stream().filter(c -> c.pageNumber() == 2).toList();
        var page3Chunks = chunks.stream().filter(c -> c.pageNumber() == 3).toList();

        assertThat(page1Chunks).hasSizeGreaterThanOrEqualTo(2);
        assertThat(page1Chunks).allSatisfy(chunk -> assertThat(chunk.content()).doesNotContain("Page three"));
        assertThat(page2Chunks).isEmpty();
        assertThat(page3Chunks).hasSize(1);
        assertThat(page3Chunks.getFirst().content()).isEqualTo("Page three stays strictly on page three.");
    }

    @Test
    void overlapsWithinSamePageOnWordBoundary() {
        var properties = new ChunkingProperties();
        properties.setMaxChars(55);
        properties.setOverlapChars(20);
        var chunker = new Chunker(properties);

        var pdf = new ExtractedPdf(1, List.of(
                new ExtractedPage(1, "alpha beta gamma delta epsilon zeta eta theta iota kappa lambda")));

        var chunks = chunker.chunk(pdf);

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(0).pageNumber()).isEqualTo(1);
        assertThat(chunks.get(1).pageNumber()).isEqualTo(1);
        // Second chunk overlaps trailing whole words from the first chunk.
        String firstChunk = chunks.get(0).content();
        String secondChunk = chunks.get(1).content();
        String lastWordOfFirst = firstChunk.substring(firstChunk.lastIndexOf(' ') + 1);
        assertThat(secondChunk).contains(lastWordOfFirst);
        assertThat(firstChunk).contains(secondChunk.substring(0, secondChunk.indexOf(' ')));
    }

    @Test
    void splitsUnbrokenTokensWithinMaxCharsAndTerminates() {
        var properties = new ChunkingProperties();
        properties.setMaxChars(20);
        properties.setOverlapChars(5);
        var chunker = new Chunker(properties);

        var pdf = new ExtractedPdf(1, List.of(new ExtractedPage(1, "x".repeat(45))));

        var chunks = chunker.chunk(pdf);

        assertThat(chunks).isNotEmpty();
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.content().length()).isLessThanOrEqualTo(20));
        assertThat(chunks.getLast().content()).endsWith("xxxxx");
    }

    @Test
    void rejectsInvalidChunkingConfiguration() {
        var zeroMax = new ChunkingProperties();
        zeroMax.setMaxChars(0);
        assertThatThrownBy(() -> new Chunker(zeroMax)).isInstanceOf(IllegalArgumentException.class);

        var negativeOverlap = new ChunkingProperties();
        negativeOverlap.setOverlapChars(-1);
        assertThatThrownBy(() -> new Chunker(negativeOverlap)).isInstanceOf(IllegalArgumentException.class);

        var equalOverlap = new ChunkingProperties();
        equalOverlap.setMaxChars(100);
        equalOverlap.setOverlapChars(100);
        assertThatThrownBy(() -> new Chunker(equalOverlap)).isInstanceOf(IllegalArgumentException.class);
    }
}
