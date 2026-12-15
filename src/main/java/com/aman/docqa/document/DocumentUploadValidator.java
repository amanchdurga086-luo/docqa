package com.aman.docqa.document;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentUploadValidator {

    private static final String PDF_MEDIA_TYPE = "application/pdf";
    private static final byte[] PDF_SIGNATURE = { '%', 'P', 'D', 'F', '-' };
    private static final int BUFFER_SIZE = 8 * 1024;

    private final DocumentRepository documentRepository;
    private final DocumentUploadProperties uploadProperties;

    public DocumentUploadValidator(
            DocumentRepository documentRepository,
            DocumentUploadProperties uploadProperties) {
        this.documentRepository = documentRepository;
        this.uploadProperties = uploadProperties;
    }

    public ValidatedDocumentUpload validate(UUID userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new DocumentUploadValidationException(DocumentUploadValidationError.FILE_MISSING);
        }
        if (!PDF_MEDIA_TYPE.equalsIgnoreCase(file.getContentType())) {
            throw new DocumentUploadValidationException(DocumentUploadValidationError.UNSUPPORTED_FILE_TYPE);
        }
        if (file.getSize() > uploadProperties.getMaxFileSize().toBytes()) {
            throw new DocumentUploadValidationException(DocumentUploadValidationError.FILE_TOO_LARGE);
        }
        if (documentRepository.countByUser_Id(userId) >= uploadProperties.getMaxDocumentsPerUser()) {
            throw new DocumentUploadValidationException(DocumentUploadValidationError.DOCUMENT_LIMIT_REACHED);
        }

        var contentHash = validatePdfSignatureAndHash(file);
        if (documentRepository.existsByUser_IdAndContentHash(userId, contentHash)) {
            throw new DocumentUploadValidationException(DocumentUploadValidationError.DUPLICATE_DOCUMENT);
        }

        return new ValidatedDocumentUpload(file.getSize(), contentHash);
    }

    private String validatePdfSignatureAndHash(MultipartFile file) {
        try (var inputStream = file.getInputStream()) {
            var digest = MessageDigest.getInstance("SHA-256");
            var signature = inputStream.readNBytes(PDF_SIGNATURE.length);
            digest.update(signature);
            if (!hasPdfSignature(signature)) {
                throw new DocumentUploadValidationException(DocumentUploadValidationError.UNSUPPORTED_FILE_TYPE);
            }

            long sizeBytes = signature.length;
            var buffer = new byte[BUFFER_SIZE];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                sizeBytes += bytesRead;
                if (sizeBytes > uploadProperties.getMaxFileSize().toBytes()) {
                    throw new DocumentUploadValidationException(DocumentUploadValidationError.FILE_TOO_LARGE);
                }
                digest.update(buffer, 0, bytesRead);
            }
            return HexFormat.of().formatHex(digest.digest());
        }
        catch (IOException exception) {
            throw new IllegalStateException("Unable to read uploaded file.", exception);
        }
        catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private boolean hasPdfSignature(byte[] signature) {
        if (signature.length != PDF_SIGNATURE.length) {
            return false;
        }
        for (var index = 0; index < PDF_SIGNATURE.length; index++) {
            if (signature[index] != PDF_SIGNATURE[index]) {
                return false;
            }
        }
        return true;
    }
}
