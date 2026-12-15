package com.aman.docqa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.aman.docqa.document.Document;
import com.aman.docqa.document.DocumentRepository;
import com.aman.docqa.document.DocumentStatus;
import com.aman.docqa.document.storage.FileStorageService;
import com.aman.docqa.ingestion.DocumentChunk;
import com.aman.docqa.ingestion.DocumentChunkRepository;
import com.aman.docqa.ingestion.StaleProcessingDocumentRecovery;
import com.aman.docqa.user.User;
import com.aman.docqa.user.UserRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionOperations;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class DocqaPostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private DocumentChunkRepository documentChunkRepository;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private StaleProcessingDocumentRecovery staleProcessingDocumentRecovery;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionOperations transactionOperations;

    private final List<UUID> createdUserIds = new ArrayList<>();
    private final List<String> createdStorageKeys = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (var storageKey : createdStorageKeys) {
            fileStorageService.delete(storageKey);
        }
        createdStorageKeys.clear();

        if (!createdUserIds.isEmpty()) {
            userRepository.deleteAllById(createdUserIds);
            createdUserIds.clear();
        }
    }

    @Test
    void actuatorHealthIsPublicWhileInfoAndMetricsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        var token = registerAndLogin("actuator-" + UUID.randomUUID() + "@example.com");
        mockMvc.perform(get("/actuator/info").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(get("/actuator/metrics").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void enforcesOwnershipIsolationCascadeDeleteAndStorageCleanupInPostgres() throws Exception {
        var emailA = "owner-a-" + UUID.randomUUID() + "@example.com";
        var emailB = "owner-b-" + UUID.randomUUID() + "@example.com";
        var tokenA = registerAndLogin(emailA);
        var tokenB = registerAndLogin(emailB);

        // Duplicate registration must return 409 EMAIL_ALREADY_EXISTS.
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + emailA + "\",\"password\":\"a-strong-password\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_EXISTS"));

        var userA = userRepository.findByEmail(emailA).orElseThrow();
        var storageKey = fileStorageService.store(
                new ByteArrayInputStream("%PDF-1.7\nOwned".getBytes(StandardCharsets.UTF_8)));
        createdStorageKeys.add(storageKey);

        var doc = new Document(userA, "owned.pdf", storageKey, "a".repeat(64), 13L);
        doc.markReady(1);
        doc = documentRepository.saveAndFlush(doc);
        documentChunkRepository.saveAndFlush(new DocumentChunk(
                doc, userA, 0, 1, "Owned content", unitVector(0)));

        // Owner sees the document; another user receives 404 (not 403).
        mockMvc.perform(get("/api/v1/documents/{id}", doc.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.originalName").value("owned.pdf"))
                .andExpect(jsonPath("$.status").value("READY"));

        mockMvc.perform(get("/api/v1/documents/{id}", doc.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("DOCUMENT_NOT_FOUND"));

        mockMvc.perform(delete("/api/v1/documents/{id}", doc.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("DOCUMENT_NOT_FOUND"));

        // Owner delete removes DB row, cascades chunks, increments documents_version, and removes stored file.
        mockMvc.perform(delete("/api/v1/documents/{id}", doc.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());

        assertThat(documentRepository.findById(doc.getId())).isEmpty();
        assertThat(documentChunkRepository.findAllByDocument_IdAndUser_IdOrderByChunkIndexAsc(doc.getId(), userA.getId()))
                .isEmpty();
        assertThat(userRepository.findById(userA.getId()).orElseThrow().getDocumentsVersion()).isEqualTo(1L);
        assertThat(fileStorageService.exists(storageKey)).isFalse();
    }

    @Test
    void pgvectorSearchFiltersByUserAndReadyStatusAndSupportsHnswIterativeScan() throws Exception {
        var emailA = "vec-a-" + UUID.randomUUID() + "@example.com";
        var emailB = "vec-b-" + UUID.randomUUID() + "@example.com";
        registerAndLogin(emailA);
        registerAndLogin(emailB);

        var userA = userRepository.findByEmail(emailA).orElseThrow();
        var userB = userRepository.findByEmail(emailB).orElseThrow();

        var readyDocA = new Document(userA, "ready-a.pdf", UUID.randomUUID().toString(), "1".repeat(64), 100L);
        readyDocA.markReady(2);
        readyDocA = documentRepository.saveAndFlush(readyDocA);

        var processingDocA = documentRepository.saveAndFlush(
                new Document(userA, "proc-a.pdf", UUID.randomUUID().toString(), "2".repeat(64), 100L));

        var failedDocA = new Document(userA, "fail-a.pdf", UUID.randomUUID().toString(), "3".repeat(64), 100L);
        failedDocA.markFailed("No extractable text (scanned PDF?)");
        failedDocA = documentRepository.saveAndFlush(failedDocA);

        var readyDocB = new Document(userB, "ready-b.pdf", UUID.randomUUID().toString(), "4".repeat(64), 100L);
        readyDocB.markReady(1);
        readyDocB = documentRepository.saveAndFlush(readyDocB);

        // Chunks on PROCESSING, FAILED, and foreign READY docs have identical query vector,
        // so only User A's READY chunks must be returned.
        documentChunkRepository.saveAllAndFlush(List.of(
                new DocumentChunk(readyDocA, userA, 0, 1, "Exact match on page 1", unitVector(0)),
                new DocumentChunk(readyDocA, userA, 1, 2, "Orthogonal page 2", unitVector(1)),
                new DocumentChunk(processingDocA, userA, 0, 1, "Processing must not leak", unitVector(0)),
                new DocumentChunk(failedDocA, userA, 0, 1, "Failed must not leak", unitVector(0)),
                new DocumentChunk(readyDocB, userB, 0, 1, "Other user must not leak", unitVector(0))));

        var queryLiteral = vectorLiteral(unitVector(0));
        var results = transactionOperations.execute(status -> {
            jdbcTemplate.execute("SET LOCAL enable_seqscan = off");
            jdbcTemplate.execute("SET LOCAL hnsw.iterative_scan = relaxed_order");
            return documentChunkRepository.findTopSimilarChunks(userA.getId(), queryLiteral, 5);
        });

        assertThat(results).hasSize(2);
        assertThat(results.get(0).getOriginalName()).isEqualTo("ready-a.pdf");
        assertThat(results.get(0).getContent()).isEqualTo("Exact match on page 1");
        assertThat(results.get(0).getPageNumber()).isEqualTo(1);
        assertThat(results.get(0).getSimilarity()).isGreaterThan(0.99);
        assertThat(results.get(1).getContent()).isEqualTo("Orthogonal page 2");
        assertThat(results.get(1).getSimilarity()).isLessThan(0.01);
    }

    @Test
    void startupRecoveryMarksOnlyStaleProcessingDocumentsAsFailed() throws Exception {
        var email = "recovery-" + UUID.randomUUID() + "@example.com";
        registerAndLogin(email);
        var user = userRepository.findByEmail(email).orElseThrow();

        var staleDoc = documentRepository.saveAndFlush(
                new Document(user, "stale.pdf", UUID.randomUUID().toString(), "5".repeat(64), 50L));
        var freshDoc = documentRepository.saveAndFlush(
                new Document(user, "fresh.pdf", UUID.randomUUID().toString(), "6".repeat(64), 50L));

        Instant twentyMinutesAgo = Instant.now().minus(20, ChronoUnit.MINUTES);
        jdbcTemplate.update(
                "UPDATE documents SET updated_at = ? WHERE id = ?",
                Timestamp.from(twentyMinutesAgo),
                staleDoc.getId());

        int recovered = staleProcessingDocumentRecovery.recoverStaleDocuments();

        assertThat(recovered).isGreaterThanOrEqualTo(1);
        assertThat(documentRepository.findById(staleDoc.getId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.FAILED);
        assertThat(documentRepository.findById(freshDoc.getId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.PROCESSING);
    }

    private String registerAndLogin(String email) throws Exception {
        var registerResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"a-strong-password\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        var userId = UUID.fromString(
                objectMapper.readTree(registerResult.getResponse().getContentAsString()).get("id").asText());
        createdUserIds.add(userId);

        var loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"a-strong-password\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private static float[] unitVector(int hotIndex) {
        var vector = new float[DocumentChunk.EMBEDDING_DIMENSIONS];
        vector[hotIndex] = 1.0f;
        return vector;
    }

    private static String vectorLiteral(float[] vector) {
        var sb = new StringBuilder(vector.length * 4 + 2);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        sb.append(']');
        return sb.toString();
    }
}
