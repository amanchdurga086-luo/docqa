package com.aman.docqa.document;

public class DocumentUploadValidationException extends RuntimeException {

    private final DocumentUploadValidationError error;

    public DocumentUploadValidationException(DocumentUploadValidationError error) {
        super(error.name());
        this.error = error;
    }

    public DocumentUploadValidationError getError() {
        return error;
    }
}
