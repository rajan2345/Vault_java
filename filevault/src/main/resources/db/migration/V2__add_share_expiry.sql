-- =============================================================================
-- Flyway Migration: V2__add_share_expiry.sql
-- Description: Adds optional expiration timestamp to file_shares for
--              time-limited share grants (NULL = never expires).
-- =============================================================================

ALTER TABLE file_shares
   ADD COLUMN expires_at TIMESTAMP WITH TIME ZONE;

-- Partial index: only indexes shares that actually have an expiration date,
-- keeping the index small and fast when most shares are permanent (NULL).

CREATE INDEX idx_file_shares_expires_at
    ON file_shares (expires_at)
    WHERE expires_at IS NOT NULL;