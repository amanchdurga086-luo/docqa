package com.aman.docqa.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

@ExtendWith(MockitoExtension.class)
class DocumentUploadValidatorTest {

    @Mock
    private DocumentRepository documentRepository;

    private DocumentUploadProperties properties;
    private DocumentUploadValidator validator;
    private UUID userId;

    @BeforeEach
    void setUp() {
        properties = new DocumentUploadProperties();
        properties.setMaxFileSize(DataSize.ofBytes(64));
        properties.setMaxDocumentsPerUser(20);
        validator = new DocumentUploadValidator(documentRepository, properties);
        userId = UUID.randomUUID();
    }

    @Test
    void rejectsNullOrEmptyFile() {
        assertThatThrownBy(() -> validator.validate(userId, null))
                .isInstanceOf(DocumentUploadValidationException.class)
                .extracting(e -> ((DocumentUploadValidationException) e).getError())
                .isEqualTo(DocumentUploadValidationError.FILE_MISSING);

        var emptyFile = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
        assertThatThrownBy(() -> validator.validate(userId, emptyFile))
                .isInstanceOf(DocumentUploadValidationException.class)
                .extracting(e -> ((DocumentUploadValidationException) e).getError())
                .isEqualTo(DocumentUploadValidationError.FILE_MISSING);
    }

    @Test
    void rejectsNonPdfMediaTypeAndInvalidPdfSignature() {
        var textFile = new MockMultipartFile("file", "notes.txt", "text/plain", "%PDF-1.7".getBytes());
        assertThatThrownBy(() -> validator.validate(userId, textFile))
                .isInstanceOf(DocumentUploadValidationException.class)
                .extracting(e -> ((DocumentUploadValidationException) e).getError())
                .isEqualTo(DocumentUploadValidationError.UNSUPPORTED_FILE_TYPE);

        var spoofedPdf = new MockMultipartFile("file", "fake.pdf", "application/pdf", "MZ\u0090\u0000fake".getBytes());
        when(documentRepository.countByUser_Id(userId)).thenReturn(0L);
        assertThatThrownBy(() -> validator.validate(userId, spoofedPdf))
                .isInstanceOf(DocumentUploadValidationException.class)
                .extracting(e -> ((DocumentUploadValidationException) e).getError())
                .isEqualTo(DocumentUploadValidationError.UNSUPPORTED_FILE_TYPE);
    }

    @Test
    void rejectsOversizedFileAndUserDocumentCapReached() {
        var oversized = new MockMultipartFile("file", "big.pdf", "application/pdf", ("%PDF-" + "a".repeat(80)).getBytes());
        assertThatThrownBy(() -> validator.validate(userId, oversized))
                .isInstanceOf(DocumentUploadValidationException.class)
                .extracting(e -> ((DocumentUploadValidationException) e).getError())
                .isEqualTo(DocumentUploadValidationError.FILE_TOO_LARGE);

        var small = new MockMultipartFile("file", "ok.pdf", "application/pdf", "%PDF-1.7".getBytes());
        when(documentRepository.countByUser_Id(userId)).thenReturn(20L);
        assertThatThrownBy(() -> validator.validate(userId, small))
                .isInstanceOf(DocumentUploadValidationException.class)
                .extracting(e -> ((DocumentUploadValidationException) e).getError())
                .isEqualTo(DocumentUploadValidationError.DOCUMENT_LIMIT_REACHED);
    }

    @Test
    void rejectsDuplicateSha256AndAcceptsValidPdf() throws Exception {
        byte[] content = "%PDF-1.7\nValid student notes".getBytes(StandardCharsets.UTF_8);
        String expectedHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        var file = new MockMultipartFile("file", "notes.pdf", "application/pdf", content);

        when(documentRepository.countByUser_Id(userId)).thenReturn(1L);
        when(documentRepository.existsByUser_IdAndContentHash(userId, expectedHash)).thenReturn(true);

        assertThatThrownBy(() -> validator.validate(userId, file))
                .isInstanceOf(DocumentUploadValidationException.class)
                .extracting(e -> ((DocumentUploadValidationException) e).getError())
                .isEqualTo(DocumentUploadValidationError.DUPLICATE_DOCUMENT);

        when(documentRepository.existsByUser_IdAndContentHash(userId, expectedHash)).thenReturn(false);
        var validated = validator.validate(userId, file);

        assertThat(validated.sizeBytes()).isEqualTo(content.length);
        assertThat(validated.contentHash()).isEqualTo(expectedHash);
    }
}
