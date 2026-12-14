package com.aman.docqa.document.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * Java NIO local-disk implementation of {@link FileStorageService} keyed strictly by generated UUIDs.
 */
@Service
public class LocalFileStorageService implements FileStorageService {

    private static final Logger LOGGER = LoggerFactory.getLogger(LocalFileStorageService.class);
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final Path rootDirectory;

    public LocalFileStorageService(FileStorageProperties properties) {
        if (properties == null || properties.getLocalDir() == null || properties.getLocalDir().toString().isBlank()) {
            throw new IllegalArgumentException("Local storage directory must not be blank.");
        }
        this.rootDirectory = properties.getLocalDir().toAbsolutePath().normalize();
        initializeStorageDirectory(this.rootDirectory);
    }

    @Override
    public String store(InputStream content) {
        if (content == null) {
            throw new IllegalArgumentException("File content stream must not be null.");
        }

        var storageKey = UUID.randomUUID().toString();
        var targetPath = resolvePath(storageKey);
        Path tempFile = null;
        try {
            // Write to a sibling temp file first so failed transfers never leave a partial target file.
            tempFile = Files.createTempFile(rootDirectory, storageKey + "-", ".tmp");
            Files.copy(content, tempFile, StandardCopyOption.REPLACE_EXISTING);
            moveAtomicallyOrFallback(tempFile, targetPath);
            return storageKey;
        }
        catch (IOException exception) {
            throw new FileStorageException("Failed to store file under key " + storageKey + ".", exception);
        }
        finally {
            cleanupTempFile(tempFile);
        }
    }

    @Override
    public Resource load(String storageKey) {
        var targetPath = resolvePath(storageKey);
        if (!Files.isRegularFile(targetPath) || !Files.isReadable(targetPath)) {
            throw new StoredFileNotFoundException("Stored file not found for key " + storageKey + ".");
        }
        return new FileSystemResource(targetPath);
    }

    @Override
    public boolean delete(String storageKey) {
        var targetPath = resolvePath(storageKey);
        try {
            return Files.deleteIfExists(targetPath);
        }
        catch (IOException exception) {
            throw new FileStorageException("Failed to delete stored file for key " + storageKey + ".", exception);
        }
    }

    @Override
    public boolean exists(String storageKey) {
        var targetPath = resolvePath(storageKey);
        return Files.isRegularFile(targetPath);
    }

    private void initializeStorageDirectory(Path directory) {
        try {
            Files.createDirectories(directory);
        }
        catch (IOException exception) {
            throw new FileStorageException("Unable to initialize local file storage directory.", exception);
        }
    }

    private Path resolvePath(String storageKey) {
        if (storageKey == null || !UUID_PATTERN.matcher(storageKey).matches()) {
            throw new InvalidStorageKeyException("Storage key must be a valid UUID.");
        }
        var resolved = rootDirectory.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootDirectory) || !rootDirectory.equals(resolved.getParent())) {
            throw new InvalidStorageKeyException("Storage key resolves outside the storage directory.");
        }
        return resolved;
    }

    private void moveAtomicallyOrFallback(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        }
        catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target);
        }
    }

    private void cleanupTempFile(Path tempFile) {
        if (tempFile == null) {
            return;
        }
        try {
            Files.deleteIfExists(tempFile);
        }
        catch (IOException exception) {
            LOGGER.warn("event=temp_file_cleanup_failed tempFile={}", tempFile.getFileName(), exception);
        }
    }
}
