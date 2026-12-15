package com.aman.docqa.ingestion;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Spring AI {@link PagePdfDocumentReader} adapter that extracts text one page at a time
 * and deterministically closes the underlying PDF document.
 */
@Component
public class SpringAiPdfTextExtractor implements PdfTextExtractor {

    private static final PdfDocumentReaderConfig PAGE_CONFIG = PdfDocumentReaderConfig.builder()
            .withPagesPerDocument(1)
            .build();
    private static final Pattern HORIZONTAL_WHITESPACE = Pattern.compile("[ \\t\\xA0]+");
    private static final Pattern EXCESSIVE_NEWLINES = Pattern.compile("\\n{3,}");

    @Override
    public ExtractedPdf extract(Resource pdfResource) {
        if (pdfResource == null) {
            throw new IllegalArgumentException("PDF resource must not be null.");
        }

        try (var reader = new ClosingPagePdfDocumentReader(pdfResource, PAGE_CONFIG)) {
            int pageCount = reader.pageCount();
            List<Document> rawPages = reader.get();
            List<ExtractedPage> pages = new ArrayList<>(rawPages.size());
            for (var rawPage : rawPages) {
                var pageNumber = extractPageNumber(rawPage);
                var normalizedText = normalizePageText(rawPage.getText());
                if (!normalizedText.isEmpty()) {
                    pages.add(new ExtractedPage(pageNumber, normalizedText));
                }
            }
            return new ExtractedPdf(pageCount, List.copyOf(pages));
        }
        catch (PdfExtractionException exception) {
            throw exception;
        }
        catch (IOException | RuntimeException exception) {
            throw new PdfExtractionException("Unable to extract text from PDF.", exception);
        }
    }

    private String normalizePageText(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "";
        }
        var normalizedLines = rawText.replace("\r\n", "\n").replace('\r', '\n')
                .lines()
                .map(line -> HORIZONTAL_WHITESPACE.matcher(line).replaceAll(" ").trim())
                .collect(Collectors.joining("\n"));
        return EXCESSIVE_NEWLINES.matcher(normalizedLines).replaceAll("\n\n").trim();
    }

    private int extractPageNumber(Document document) {
        var rawPageNumber = document.getMetadata().get(PagePdfDocumentReader.METADATA_START_PAGE_NUMBER);
        if (rawPageNumber instanceof Number number) {
            return number.intValue();
        }
        throw new PdfExtractionException("Extracted PDF page is missing page_number metadata.");
    }

    private static final class ClosingPagePdfDocumentReader extends PagePdfDocumentReader implements AutoCloseable {

        private ClosingPagePdfDocumentReader(Resource pdfResource, PdfDocumentReaderConfig config) {
            super(pdfResource, config);
        }

        private int pageCount() {
            return this.document.getNumberOfPages();
        }

        @Override
        public void close() throws IOException {
            this.document.close();
        }
    }
}
