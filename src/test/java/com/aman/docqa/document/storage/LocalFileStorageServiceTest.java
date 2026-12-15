package com.aman.docqa.document.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class LocalFileStorageServiceTest {

    @TempDir
    Path tempDir;

    private Path storageDir;
    private LocalFileStorageService storageService;

    @BeforeEach
    void setUp() {
        storageDir = tempDir.resolve("nested/uploads");
        var properties = new FileStorageProperties();
        properties.setLocalDir(storageDir);
        storageService = new LocalFileStorageService(properties);
    }

    @Test
    void constructorCreatesStorageDirectoryWhenMissing() {
        assertThat(Files.isDirectory(storageDir)).isTrue();
    }

    @Test
    void storeLoadAndDeleteLifecycleUsesUuidKey() throws IOException {
        byte[] payload = "%PDF-1.7\nSample student notes".getBytes(StandardCharsets.UTF_8);

        String storageKey = storageService.store(new ByteArrayInputStream(payload));

        assertThat(UUID.fromString(storageKey).toString()).isEqualTo(storageKey);
        assertThat(storageService.exists(storageKey)).isTrue();
        assertThat(Files.isRegularFile(storageDir.resolve(storageKey))).isTrue();

        var resource = storageService.load(storageKey);
        try (var inputStream = resource.getInputStream()) {
            assertThat(inputStream.readAllBytes()).isEqualTo(payload);
        }

        assertThat(storageService.delete(storageKey)).isTrue();
        assertThat(storageService.exists(storageKey)).isFalse();
        assertThat(storageService.delete(storageKey)).isFalse();
    }

    @Test
    void loadThrowsWhenStoredFileDoesNotExist() {
        String missingKey = UUID.randomUUID().toString();

        assertThatThrownBy(() -> storageService.load(missingKey))
                .isInstanceOf(StoredFileNotFoundException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { " ", "../secret.pdf", "sub/file.pdf", "not-a-uuid", "1-2-3-4-5" })
    void rejectsMalformedOrTraversalStorageKeys(String invalidKey) {
        assertThatThrownBy(() -> storageService.load(invalidKey))
                .isInstanceOf(InvalidStorageKeyException.class);
        assertThatThrownBy(() -> storageService.delete(invalidKey))
                .isInstanceOf(InvalidStorageKeyException.class);
        assertThatThrownBy(() -> storageService.exists(invalidKey))
                .isInstanceOf(InvalidStorageKeyException.class);
    }

    @Test
    void storeRejectsNullInputStream() {
        assertThatThrownBy(() -> storageService.store(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void storeCleansUpTempFileWhenStreamReadFails() throws IOException {
        InputStream failingStream = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("simulated read failure");
            }
        };

        assertThatThrownBy(() -> storageService.store(failingStream))
                .isInstanceOf(FileStorageException.class);

        try (var entries = Files.list(storageDir)) {
            assertThat(entries.toList()).isEmpty();
        }
    }
}
