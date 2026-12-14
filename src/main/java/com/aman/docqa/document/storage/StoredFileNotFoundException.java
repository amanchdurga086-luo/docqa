package com.aman.docqa.document.storage;

/**
 * Thrown when a requested file cannot be found or read for a valid storage key.
 */
public class StoredFileNotFoundException extends FileStorageException {

    public StoredFileNotFoundException(String message) {
        super(message);
    }
}
