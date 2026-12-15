package com.aman.docqa.ingestion;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for startup recovery of stale PROCESSING documents.
 */
@Component
@Validated
@ConfigurationProperties(prefix = "app.ingestion.recovery")
public class IngestionRecoveryProperties {

    @NotNull
    private Duration staleTimeout = Duration.ofMinutes(10);

    public Duration getStaleTimeout() {
        return staleTimeout;
    }

    public void setStaleTimeout(Duration staleTimeout) {
        this.staleTimeout = staleTimeout;
    }
}
