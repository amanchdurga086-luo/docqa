package com.aman.docqa.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

class SpringAiPdfTextExtractorTest {

    private final SpringAiPdfTextExtractor extractor = new SpringAiPdfTextExtractor();

    @Test
    void extractsTextPerPageWithOneBasedPageNumbers() throws IOException {
        byte[] pdfBytes = createPdfWithPages(
                "Operating systems manage processes and threads.",
                null,
                "Virtual memory maps virtual pages to physical frames.");

        var extracted = extractor.extract(new ByteArrayResource(pdfBytes));

        assertThat(extracted.pageCount()).isEqualTo(3);
        assertThat(extracted.pages()).hasSize(2);
        assertThat(extracted.pages().get(0).pageNumber()).isEqualTo(1);
        assertThat(extracted.pages().get(0).text()).contains("Operating systems manage processes and threads.");
        assertThat(extracted.pages().get(1).pageNumber()).isEqualTo(3);
        assertThat(extracted.pages().get(1).text()).contains("Virtual memory maps virtual pages to physical frames.");
    }

    @Test
    void returnsEmptyPagesAndExactPageCountForScannedOrBlankPdf() throws IOException {
        byte[] blankPdf = createPdfWithPages(null, "   ");

        var extracted = extractor.extract(new ByteArrayResource(blankPdf));

        assertThat(extracted.pageCount()).isEqualTo(2);
        assertThat(extracted.pages()).isEmpty();
    }

    @Test
    void throwsPdfExtractionExceptionForCorruptPdfBytes() {
        var corruptResource = new ByteArrayResource("not-a-valid-pdf".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> extractor.extract(corruptResource))
                .isInstanceOf(PdfExtractionException.class);
    }

    @Test
    void rejectsNullResource() {
        assertThatThrownBy(() -> extractor.extract(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private byte[] createPdfWithPages(String... pageTexts) throws IOException {
        try (var document = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (var text : pageTexts) {
                var page = new PDPage();
                document.addPage(page);
                if (text != null) {
                    try (var stream = new PDPageContentStream(document, page)) {
                        stream.beginText();
                        stream.setFont(font, 12);
                        stream.newLineAtOffset(50, 700);
                        stream.showText(text);
                        stream.endText();
                    }
                }
            }
            document.save(out);
            return out.toByteArray();
        }
    }
}
