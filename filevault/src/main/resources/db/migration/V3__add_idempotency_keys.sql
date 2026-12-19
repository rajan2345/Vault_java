-- =============================================================================
-- Flyway Migration: V3__add_idempotency_keys.sql
-- Description: Stores per-user Idempotency-Key records so retried file uploads
--              return the original UploadResponse without duplicate writes.
-- =============================================================================

CREATE TABLE idempotency_keys (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    idempotency_key VARCHAR(128) NOT NULL,
    file_id UUID NOT NULL REFERENCES user_files(id) ON DELETE CASCADE,
    deduplicated BOOLEAN NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_idempotency_user_key UNIQUE (user_id, idempotency_key)
);

CREATE INDEX idx_idempotency_keys_user_key
    ON idempotency_keys (user_id, idempotency_key);