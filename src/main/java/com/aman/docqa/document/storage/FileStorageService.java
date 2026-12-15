package com.aman.docqa.document.storage;

import java.io.InputStream;

import org.springframework.core.io.Resource;

/**
 * Abstraction for storing, loading, and deleting uploaded PDF files by generated storage key.
 */
public interface FileStorageService {

    /**
     * Stores the given byte stream under a newly generated UUID-based key and returns that key.
     */
    String store(InputStream content);

    /**
     * Loads a previously stored file as a readable {@link Resource}.
     */
    Resource load(String storageKey);

    /**
     * Deletes the stored file for {@code storageKey} if present, returning {@code true} if removed.
     */
    boolean delete(String storageKey);

    /**
     * Returns {@code true} if a file exists for {@code storageKey}.
     */
    boolean exists(String storageKey);
}
