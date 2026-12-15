package com.aman.docqa.document;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

@Component
@Validated
@ConfigurationProperties(prefix = "app.upload")
public class DocumentUploadProperties {

    @NotNull
    private DataSize maxFileSize = DataSize.ofMegabytes(10);

    @Min(1)
    private int maxDocumentsPerUser = 20;

    @Min(1)
    private int maxPagesPerDocument = 200;

    public DataSize getMaxFileSize() {
        return maxFileSize;
    }

    public void setMaxFileSize(DataSize maxFileSize) {
        this.maxFileSize = maxFileSize;
    }

    public int getMaxDocumentsPerUser() {
        return maxDocumentsPerUser;
    }

    public void setMaxDocumentsPerUser(int maxDocumentsPerUser) {
        this.maxDocumentsPerUser = maxDocumentsPerUser;
    }

    public int getMaxPagesPerDocument() {
        return maxPagesPerDocument;
    }

    public void setMaxPagesPerDocument(int maxPagesPerDocument) {
        this.maxPagesPerDocument = maxPagesPerDocument;
    }
}
