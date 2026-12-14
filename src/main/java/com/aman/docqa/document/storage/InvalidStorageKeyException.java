package com.aman.docqa.document.storage;

/**
 * Thrown when a storage key is malformed or violates storage directory containment.
 */
public class InvalidStorageKeyException extends FileStorageException {

    public InvalidStorageKeyException(String message) {
        super(message);
    }
}
