CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE users (
    id                UUID PRIMARY KEY,
    email             VARCHAR(255) NOT NULL,
    password_hash     VARCHAR(100) NOT NULL,
    documents_version BIGINT       NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_users_email UNIQUE (email)
);

CREATE TABLE documents (
    id             UUID PRIMARY KEY,
    user_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    original_name  VARCHAR(255) NOT NULL,
    storage_key    VARCHAR(255) NOT NULL,
    content_hash   CHAR(64)     NOT NULL,
    size_bytes     BIGINT       NOT NULL,
    page_count     INTEGER,
    status         VARCHAR(20)  NOT NULL,
    failure_reason VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_documents_status CHECK (status IN ('PROCESSING', 'READY', 'FAILED')),
    CONSTRAINT uq_documents_user_hash UNIQUE (user_id, content_hash)
);

CREATE INDEX idx_documents_user_created ON documents (user_id, created_at DESC);

CREATE TABLE document_chunks (
    id          UUID PRIMARY KEY,
    document_id UUID        NOT NULL REFERENCES documents (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    chunk_index INTEGER     NOT NULL,
    page_number INTEGER     NOT NULL,
    content     TEXT        NOT NULL,
    embedding   VECTOR(768) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_chunks_position UNIQUE (document_id, chunk_index)
);

CREATE INDEX idx_chunks_user ON document_chunks (user_id);
CREATE INDEX idx_chunks_embedding ON document_chunks USING hnsw (embedding vector_cosine_ops);
