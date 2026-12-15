# DocQA

AI-powered private PDF Question & Answering backend for students, built with **Java 21**, **Spring Boot 4.1.3**, **Spring AI 2.0.2**, **PostgreSQL 16 + pgvector**, and **Google Gemini**.

Users register, upload their own PDFs, and ask natural-language questions answered strictly from their uploaded documents with verifiable document names, exact 1-based page numbers, and source snippets. When no relevant chunk meets the similarity threshold, DocQA skips the LLM call and returns `"I couldn't find this in your documents."`.

## Architecture Overview

- **Modular Monolith (`com.aman.docqa`)**:
  - `auth` / `user`: Email/password registration (BCrypt), stateless HS256 JWT login (60-minute expiry), `ROLE_USER`.
  - `document`: PDF upload validation (MIME type, `%PDF-` signature, size, per-user cap, SHA-256 deduplication), UUID-keyed local file storage (`FileStorageService`), owner-scoped CRUD (`404` for foreign resources), post-commit file cleanup.
  - `ingestion`: Bounded `@Async` executor (`503 SERVICE_BUSY` when full), page-based PDF extraction (`PagePdfDocumentReader`), page-bounded chunking, batched `gemini-embedding-2` (768-dim) embeddings with exponential backoff, transactional chunk persistence, and startup recovery for stale `PROCESSING` documents.
  - `qa`: Question validation, user-scoped pgvector cosine-similarity retrieval (`READY` documents only), context-only data-isolated prompting, Gemini chat generation with retries (`503 LLM_UNAVAILABLE`), and verifiable metadata citation mapping.
  - `common` / `config`: RFC 9457 Problem Details (`errorCode`, `traceId`), `X-Request-Id` MDC propagation, Spring Security JWT + problem handlers, OpenAPI/Swagger UI.

## Gemini API Data-Sharing Notice

> **Important Privacy Disclosure:** Text extracted from uploaded PDFs and questions submitted to `POST /api/v1/questions` are sent to **Google's Gemini API** for embedding generation (`gemini-embedding-2`) and answer generation. Under Google AI Studio's Gemini API terms, **Free tier** inputs and outputs may be reviewed and used by Google to improve its products and models, whereas **Paid tier** data is not used to train or improve Google's models. Upgrade to a Paid tier (or avoid uploading confidential material) before processing sensitive documents.

## Local Development

### Prerequisites

- **Java 21**
- **Docker** (for PostgreSQL 16 with `pgvector`)
- A **Google Gemini API key** (`GEMINI_API_KEY`) for live PDF ingestion and Q&A

### 1. Start PostgreSQL + pgvector

```bash
docker compose up -d
```

This starts `pgvector/pgvector:pg16` (`docqa-db`) on `localhost:5432` with database `docqa` and user/password `docqa` / `docqa123`. Flyway automatically runs `src/main/resources/db/migration/V1__init.sql` on startup (`CREATE EXTENSION IF NOT EXISTS vector`, tables `users`, `documents`, `document_chunks`, and indexes including HNSW cosine index).

### 2. Set Environment Variables & Run

```powershell
$env:JWT_SECRET = "replace-with-a-random-secret-at-least-32-bytes"
$env:GEMINI_API_KEY = "your-google-gemini-api-key"
.\mvnw.cmd spring-boot:run
```

On Windows, `./mvnw.cmd test` runs the full unit, WebMvc, and PostgreSQL integration test suite (requires `docqa-db` running for `DocqaApplicationTests`, `DocqaPostgresIntegrationTest`, and `OpenApiDocsTest`).

### 3. API & Swagger UI

- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **OpenAPI 3 Spec:** `http://localhost:8080/v3/api-docs`
- **Public Health Check:** `GET http://localhost:8080/actuator/health` (`info` and `metrics` require Bearer JWT)

## Environment Configuration

All settings in `src/main/resources/application.properties` can be overridden via environment variables or Spring relaxed-binding properties:

| Variable / Property | Default | Purpose |
|---|---|---|
| `JWT_SECRET` (`app.jwt.secret`) | dev placeholder | HS256 JWT signing secret (minimum 32 UTF-8 bytes; **must be set in production**) |
| `app.jwt.expiry-minutes` | `60` | Access token lifetime in minutes |
| `GEMINI_API_KEY` | dev placeholder | Google Gemini API key (**required for live embeddings and Q&A**) |
| `GEMINI_CHAT_MODEL` | `gemini-2.5-flash` | Gemini chat model for Q&A |
| `spring.datasource.url` / `username` / `password` | local `docqa-db` | PostgreSQL JDBC connection |
| `UPLOAD_DIR` (`app.storage.local-dir`) | `./data/uploads` | Local directory for UUID-keyed PDF storage |
| `app.upload.max-file-size` | `10MB` | Maximum PDF upload size |
| `app.upload.max-documents-per-user` | `20` | Maximum stored documents per user |
| `app.upload.max-pages-per-document` | `200` | Maximum PDF pages allowed during ingestion |
| `app.ingestion.executor.*` | `core=2, max=4, queue=20` | Bounded async ingestion pool (`503 SERVICE_BUSY` when full) |
| `app.ingestion.chunking.max-chars` / `overlap-chars` | `2000` / `250` | Page-bounded chunk size and overlap |
| `app.ingestion.embedding.*` | `batch=20, retries=3` | Gemini embedding batch size and retry backoff |
| `app.ingestion.recovery.stale-timeout` | `10m` | Startup timeout for marking stuck `PROCESSING` docs as `FAILED` |
| `app.qa.top-k` / `similarity-threshold` / `snippet-max-length` | `5` / `0.45` / `200` | Vector retrieval and citation snippet configuration |

## Deployment

- **Database:** Provision PostgreSQL 13+ with `pgvector` support (e.g., Render Managed Postgres supports `pgvector` on PostgreSQL 13+; Flyway enables `CREATE EXTENSION IF NOT EXISTS vector` in `V1__init.sql`).
- **Storage (Single Instance MVP):** Mount a persistent disk volume for `UPLOAD_DIR` (`app.storage.local-dir`). Before scaling horizontally across multiple instances, replace `LocalFileStorageService` with an S3-compatible `FileStorageService` implementation.
- **Secrets & Security:** Always terminate TLS/HTTPS in front of the service, set a strong random `JWT_SECRET` (>= 32 bytes) and `GEMINI_API_KEY` via secret environment variables, and restrict `springdoc` endpoints (`springdoc.api-docs.enabled=false`, `springdoc.swagger-ui.enabled=false`) if you do not want public API docs in production.
