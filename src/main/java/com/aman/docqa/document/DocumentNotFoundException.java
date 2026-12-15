package com.aman.docqa.document;

import java.util.UUID;

/**
 * Thrown when a requested document does not exist or does not belong to the caller.
 */
public class DocumentNotFoundException extends RuntimeException {

    public DocumentNotFoundException(UUID documentId) {
        super("Document not found: " + documentId);
    }
}
