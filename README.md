# DocQA — AI-Powered Document Question Answering

DocQA is a full-stack application that lets users upload PDF documents and ask questions about their contents in natural language. It uses Retrieval-Augmented Generation (RAG) to retrieve relevant passages from a user's documents before generating an answer, and displays source citations so the answer can be checked against the original material.

> **Project status:** Working development build. Authentication, PDF upload and processing, document listing/deletion, question answering, and source citations have been exercised locally. External API availability and model names can change; configure a currently supported Gemini chat model before running the backend.

## Contents

- [Problem this project solves](#problem-this-project-solves)
- [Features](#features)
- [Demo](#demo)
- [How it works](#how-it-works)
- [Technology stack](#technology-stack)
- [Project structure](#project-structure)
- [Prerequisites](#prerequisites)
- [Getting started](#getting-started)
- [Environment configuration](#environment-configuration)
- [API overview](#api-overview)
- [Important notes and limits](#important-notes-and-limits)
- [Troubleshooting](#troubleshooting)
- [Future improvements](#future-improvements)

## Problem this project solves

Important information is often buried in long PDFs such as lecture notes, textbooks, reports, and technical documents. Searching manually takes time, while a general-purpose chatbot may answer from information that is not present in the user's files.

DocQA addresses this by allowing a user to:

1. Upload their own PDF documents.
2. Ask questions in ordinary language instead of searching page by page.
3. Receive answers based on retrieved passages from their uploaded documents.
4. Review the source document, page number, and text snippet used to support an answer.
5. Receive an explicit “I couldn't find this in your documents” response when relevant information is not retrieved.

## Features

### Authentication and privacy

- User registration and login using email and password.
- Password hashing with BCrypt.
- JWT-based authentication using Spring Security.
- User-scoped document listing, retrieval, deletion, and question answering.

### Document management

- PDF upload through a browser interface.
- Asynchronous PDF text extraction and document ingestion.
- Document processing states: `PROCESSING`, `READY`, and `FAILED`.
- Document list with pagination and status information.
- Delete uploaded documents.
- Duplicate-content detection for uploads by the same user.

### AI question answering

- Natural-language questions across the current user's `READY` documents.
- Retrieval using vector embeddings and similarity search.
- Answers generated using Google Gemini.
- Source citations containing the document name, page number, and a supporting snippet.
- A not-found response when no relevant document content is retrieved.
- Markdown rendering for readable answers, including headings and lists.

## Demo

### Login

![DocQA login page](docs/images/login.png.webp)

### Registration

![DocQA registration page](docs/images/register.png.webp)

### Unified workspace — document management and AI assistant

![DocQA dashboard with uploaded documents, an AI answer, and source citation](docs/images/dashboard.png.webp)

## How it works

DocQA follows a Retrieval-Augmented Generation (RAG) workflow:

1. **Upload:** The authenticated user uploads a PDF.
2. **Extract:** The backend extracts text and page information from the PDF.
3. **Chunk:** Extracted text is divided into smaller chunks for retrieval.
4. **Embed:** The backend generates vector embeddings using Google's Gemini embedding model.
5. **Store:** Document metadata, chunks, and vectors are stored in PostgreSQL with pgvector. The original PDF is stored in the configured local file-storage directory.
6. **Retrieve:** When a question arrives, the backend embeds the question and searches the current user's `READY` document chunks for similar content.
7. **Generate:** Relevant passages are sent to the configured Gemini chat model to generate a grounded answer.
8. **Cite:** The response includes citations mapped to the source document and page.

The Q&A endpoint searches across all `READY` documents belonging to the authenticated user. The current API does not accept a document ID to restrict a question to one selected PDF.

## Technology stack

| Area | Technologies |
|---|---|
| Frontend | React 19, JavaScript, Vite 8 |
| Frontend routing and UI | React Router, Lucide React |
| Answer rendering | react-markdown, remark-gfm |
| Backend | Java 21, Spring Boot 4.1.3, Spring Web MVC |
| AI integration | Spring AI 2.0.2, Google Gemini chat and embedding models |
| Database | PostgreSQL, pgvector extension |
| Persistence and migrations | Spring Data JPA / Hibernate, Flyway |
| Security | Spring Security, JWT resource-server support, BCrypt |
| Build tools | Maven Wrapper, npm |
| API documentation | Springdoc OpenAPI / Swagger UI |

## Project structure

The repository is organized as a Spring Boot backend at the root and a Vite frontend under `frontend/docqa-frontend`.

```text
docqa/
├── .mvn/                         # Maven Wrapper configuration
├── frontend/
│   └── docqa-frontend/
│       ├── public/
│       ├── src/
│       │   ├── assets/
│       │   ├── pages/             # Dashboard, Login, Register
│       │   ├── services/          # API client and token handling
│       │   ├── styles/            # Page styles
│       │   ├── App.jsx
│       │   ├── App.css
│       │   └── main.jsx
│       ├── package.json
│       └── .env                   # Local frontend environment (not committed)
├── src/
│   ├── main/
│   │   ├── java/com/aman/docqa/
│   │   │   ├── auth/              # Registration, login, JWT services
│   │   │   ├── common/            # Error handling, logging, retry support
│   │   │   ├── config/            # Security, async, AI configuration
│   │   │   ├── document/          # Document API, service, storage, DTOs
│   │   │   ├── ingestion/         # PDF extraction, chunking, embeddings
│   │   │   ├── qa/                # Retrieval, LLM answer generation, citations
│   │   │   └── user/              # User domain and persistence
│   │   └── resources/
│   │       ├── db/migration/      # Flyway SQL migrations
│   │       └── application.properties
│   └── test/
├── data/                         # Local PDF storage (configured by UPLOAD_DIR)
├── docker-compose.yml            # Database/container configuration
├── mvnw
├── mvnw.cmd
└── pom.xml
```

> The tree above highlights the main areas rather than every Java class. Keep your actual checked-in folder names as the source of truth.

## Prerequisites

Install the following before running the project:

- **Java JDK 21** — required by the backend.
- **Node.js** — use a current LTS release compatible with Vite 8 (Node.js 20.19+ or 22.12+).
- **npm** — installed with Node.js.
- **Docker Desktop** (or Docker Engine with the Docker Compose plugin) to start the database using the included Compose file.
- **PostgreSQL 16 with pgvector** is provided by the `pgvector/pgvector:pg16` image in `docker-compose.yml`; you do not need to install PostgreSQL separately when using this option.
- **Google AI Studio API key** with access to the configured Gemini chat and embedding models.
- Git.

You do not need to install Maven globally because the repository includes Maven Wrapper scripts (`mvnw` / `mvnw.cmd`).

## Getting started

### 1. Clone the repository

```bash
git clone https://github.com/amanchdurga086-luo/docqa.git
cd docqa
```

### 2. Start PostgreSQL with pgvector

The repository includes a `docker-compose.yml` that starts a PostgreSQL 16 container using the `pgvector/pgvector:pg16` image.

From the repository root, run:

```bash
docker compose up -d db
```

The Compose service creates:

| Setting | Value |
|---|---|
| Container name | `docqa-db` |
| Database | `docqa` |
| Database user | `docqa` |
| Published port | `5432` |
| Persistent volume | `docqa-data` |

The image includes pgvector support. The `vector` extension must also be enabled in the `docqa` database. Check whether your Flyway migration enables it; if it does not, connect to the database and run:

```sql
CREATE EXTENSION IF NOT EXISTS vector;
```

The project uses Flyway migrations and `spring.jpa.hibernate.ddl-auto=validate`; the remaining application schema is managed by the checked-in migration scripts.

To stop the database container without deleting its stored data:

```bash
docker compose down
```

The named volume `docqa-data` keeps database data between container restarts. **Do not run `docker compose down -v` unless you intentionally want to delete that volume and its database data.**

### 3. Configure backend environment variables

The backend reads configuration from Spring properties and environment variables. The checked-in configuration supports these variables:

| Variable | Purpose | Example / default |
|---|---|---|
| `SPRING_DATASOURCE_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/docqa` |
| `SPRING_DATASOURCE_USERNAME` | Database username | `docqa` |
| `SPRING_DATASOURCE_PASSWORD` | Database password | Set your own value |
| `GEMINI_API_KEY` | Google Gemini API key for chat and embeddings | Required |
| `GEMINI_CHAT_MODEL` | Gemini chat model name | Set to a currently supported model; the working development setup used `gemini-3.5-flash-lite` |
| `JWT_SECRET` | Secret used to sign/verify JWTs | Use a random secret of at least 32 characters |
| `SERVER_PORT` | Backend HTTP port | `8081` for the frontend configuration below |
| `UPLOAD_DIR` | Directory for uploaded PDF files | `./data/uploads` |

**PowerShell (Windows):** run these commands in the terminal that you will use to start the backend. Replace every example secret/password with your own values.

```powershell
$env:SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/docqa"
$env:SPRING_DATASOURCE_USERNAME="docqa"
$env:SPRING_DATASOURCE_PASSWORD="docqa123" # Must match docker-compose.yml
$env:GEMINI_API_KEY="your-google-ai-studio-api-key"
$env:GEMINI_CHAT_MODEL="gemini-3.5-flash-lite"
$env:JWT_SECRET="replace-with-a-random-secret-at-least-32-characters-long"
$env:SERVER_PORT="8081"
$env:UPLOAD_DIR="./data/uploads"
```

**macOS / Linux:** export the equivalent variables in the shell before starting the backend:

```bash
export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/docqa"
export SPRING_DATASOURCE_USERNAME="docqa"
export SPRING_DATASOURCE_PASSWORD="docqa123" # Must match docker-compose.yml
export GEMINI_API_KEY="your-google-ai-studio-api-key"
export GEMINI_CHAT_MODEL="gemini-3.5-flash-lite"
export JWT_SECRET="replace-with-a-random-secret-at-least-32-characters-long"
export SERVER_PORT="8081"
export UPLOAD_DIR="./data/uploads"
```

These are shell environment variables, not a `.env` file automatically loaded by Spring Boot. If you prefer a backend `.env` file, add a dotenv loader or configure your IDE/run script to load it; do not assume Spring Boot reads it by itself.

### 4. Start the backend

From the repository root:

**Windows PowerShell:**

```powershell
.\mvnw.cmd clean spring-boot:run
```

**macOS / Linux:**

```bash
chmod +x ./mvnw
./mvnw clean spring-boot:run
```

The backend should start at `http://localhost:8081` when `SERVER_PORT=8081` is set. Check the startup log for the actual port. Health endpoint:

```text
http://localhost:8081/actuator/health
```

Swagger UI (if enabled):

```text
http://localhost:8081/swagger-ui/index.html
```

### 5. Configure and start the frontend

Open a second terminal:

```bash
cd frontend/docqa-frontend
npm ci
```

Create a `.env` file in `frontend/docqa-frontend/`:

```env
VITE_API_BASE_URL=http://localhost:8081
```

Start the Vite development server:

```bash
npm run dev
```

Open the local URL printed by Vite (normally `http://localhost:5173`). Register an account, sign in, upload a PDF, wait until its status becomes `READY`, and then ask a question.

### 6. Verify the production frontend build

From `frontend/docqa-frontend/`:

```bash
npm run lint
npm run build
```

Vite writes the production build to `dist/`.

## Environment configuration

- Never commit `.env` files containing real credentials.
- Keep `GEMINI_API_KEY`, database passwords, and `JWT_SECRET` private.
- Use a different, strong `JWT_SECRET` outside local development.
- The backend configuration shown in this project has a local-development database fallback and a development-only JWT fallback. Override them using environment variables; do not use fallback secrets in a deployed environment.
- The frontend variable must start with `VITE_` to be exposed to Vite client code. Do not put secrets in frontend environment variables.
- After changing a Vite environment variable, restart the Vite dev server.

## API overview

Base URL for the local setup described above: `http://localhost:8081`.

| Method | Endpoint | Authentication | Description |
|---|---|---|---|
| `POST` | `/api/v1/auth/register` | Public | Register with email and password |
| `POST` | `/api/v1/auth/login` | Public | Sign in and receive an access token |
| `POST` | `/api/v1/documents` | Bearer token | Upload a PDF (`multipart/form-data`, field name `file`) |
| `GET` | `/api/v1/documents?page=0&size=20` | Bearer token | List the current user's documents |
| `GET` | `/api/v1/documents/{id}` | Bearer token | Get document status/details |
| `DELETE` | `/api/v1/documents/{id}` | Bearer token | Delete a document |
| `POST` | `/api/v1/questions` | Bearer token | Ask across the current user's `READY` documents |

For protected endpoints, send:

```http
Authorization: Bearer <accessToken>
```

The question request body is:

```json
{
  "question": "Summarize the main topics in my uploaded notes."
}
```

The API returns an answer, a `found` flag, and a list of citations. See the source controllers and DTOs for the authoritative request/response definitions.

## Important notes and limits

- The current upload configuration is set to a maximum file size of **10 MB**, **200 pages per document**, and **20 documents per user**. These are configurable backend settings.
- Only valid PDF files are accepted.
- A newly uploaded document is not immediately searchable. Wait for its status to change from `PROCESSING` to `READY`.
- Documents in `FAILED` state are not used for question answering. Check `failureReason` and backend logs for the cause.
- Questions search all `READY` documents owned by the signed-in user, not a single selected document.
- Gemini model availability can change. If the chat model returns a model-not-found or unavailable error, set `GEMINI_CHAT_MODEL` to a model currently available to your Google AI Studio API key.
- The current frontend stores the access token in `sessionStorage`. This is convenient for the development version, but JavaScript-accessible storage has XSS-related security risks. Apply appropriate production security hardening before deploying publicly.

## Troubleshooting

| Problem | What to check |
|---|---|
| Backend cannot connect to PostgreSQL | Confirm Docker is running and `docker compose up -d db` completed; check that port `5432` is available and the JDBC URL, username, and password match `docker-compose.yml`. |
| `relation` or schema validation errors at startup | Confirm Flyway migrations ran successfully and the database schema matches the migration scripts. |
| `type "vector" does not exist` | Confirm you are using the `pgvector/pgvector:pg16` image and enable the extension in the `docqa` database with `CREATE EXTENSION IF NOT EXISTS vector;` if the Flyway migration has not already enabled it. |
| Gemini returns 401/403 | Verify `GEMINI_API_KEY`, its permissions, and API access. |
| Gemini returns 404/model not found | Check `GEMINI_CHAT_MODEL`; the model name may no longer be available to new users or your API key. |
| Document status becomes `FAILED` | Inspect the backend log. Failures can occur during PDF extraction or embedding generation. |
| Upload returns duplicate-document conflict | The same user has already uploaded a file with identical content. |
| Frontend cannot reach backend / CORS error | Confirm backend is running on the URL in `VITE_API_BASE_URL` and that the backend CORS configuration allows the Vite origin (`http://localhost:5173`). |
| Frontend shows unauthorized responses | Sign in again and verify the Bearer token is being attached to protected API requests. |
| Changes to frontend `.env` have no effect | Stop and restart the Vite development server. |

## Future improvements

- Persistent conversation history.
- Retry or reprocess documents that fail ingestion.
- Improved document preview and page navigation.
- More granular retrieval controls and document-scoped questions.
- Production-ready token lifecycle and security hardening.
- Deployment configuration, observability, and automated integration tests.

## Contributing

1. Fork the repository.
2. Create a feature branch.
3. Keep changes focused and add tests where practical.
4. Run backend tests and frontend lint/build checks.
5. Open a pull request describing the change.

