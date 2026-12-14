package com.aman.docqa.document.storage;

import java.nio.file.Path;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for document file storage.
 */
@Component
@Validated
@ConfigurationProperties(prefix = "app.storage")
public class FileStorageProperties {

    @NotNull
    private Path localDir = Path.of("data", "uploads");

    public Path getLocalDir() {
        return localDir;
    }

    public void setLocalDir(Path localDir) {
        this.localDir = localDir;
    }
}
