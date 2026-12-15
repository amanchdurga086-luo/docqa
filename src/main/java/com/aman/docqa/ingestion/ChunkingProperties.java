package com.aman.docqa.ingestion;

import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for page-bounded PDF text chunking.
 */
@Component
@Validated
@ConfigurationProperties(prefix = "app.ingestion.chunking")
public class ChunkingProperties {

    @Min(1)
    private int maxChars = 2000;

    @Min(0)
    private int overlapChars = 250;

    public int getMaxChars() {
        return maxChars;
    }

    public void setMaxChars(int maxChars) {
        this.maxChars = maxChars;
    }

    public int getOverlapChars() {
        return overlapChars;
    }

    public void setOverlapChars(int overlapChars) {
        this.overlapChars = overlapChars;
    }
}
