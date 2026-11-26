-- =============================================================================
-- Flyway Migration: V1__initial_schema.sql
-- Description: Core schema for Content-Addressable Storage (CAS) File Vault
-- =============================================================================

-- Enable pgcrypto extension for secure UUID generation (PostgreSQL 16)
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- =============================================================================
-- 1. USERS TABLE
-- Manages authentication, RBAC roles, and per-user storage quotas.
-- =============================================================================
CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(50) NOT NULL UNIQUE,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'ROLE_USER' 
        CONSTRAINT chk_users_role CHECK (role IN ('ROLE_USER', 'ROLE_ADMIN')),
    storage_quota_bytes BIGINT NOT NULL DEFAULT 10485760, -- 10 MB default quota per spec
    used_storage_bytes BIGINT NOT NULL DEFAULT 0 
        CONSTRAINT chk_users_used_storage CHECK (used_storage_bytes >= 0),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_users_username ON users(username);
CREATE INDEX idx_users_email ON users(email);

-- =============================================================================
-- 2. FOLDERS TABLE
-- Hierarchical directory structure per user.
-- =============================================================================
CREATE TABLE folders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    parent_id UUID REFERENCES folders(id) ON DELETE CASCADE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_folders_user_parent_name UNIQUE NULLS NOT DISTINCT (user_id, parent_id, name)
);

CREATE INDEX idx_folders_user_id ON folders(user_id);
CREATE INDEX idx_folders_parent_id ON folders(parent_id);

-- =============================================================================
-- 3. FILE CONTENTS TABLE (The Physical CAS Layer)
-- Immutable physical blob metadata deduplicated by SHA-256 hash.
-- =============================================================================
CREATE TABLE file_contents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    sha256_hash VARCHAR(64) NOT NULL UNIQUE,
    file_size_bytes BIGINT NOT NULL CONSTRAINT chk_file_contents_size CHECK (file_size_bytes >= 0),
    storage_path VARCHAR(512) NOT NULL,
    reference_count INT NOT NULL DEFAULT 1 
        CONSTRAINT chk_file_contents_ref_count CHECK (reference_count >= 0),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Unique hash index ensures ultra-fast duplicate detection on upload
CREATE UNIQUE INDEX idx_file_contents_hash ON file_contents(sha256_hash);

-- =============================================================================
-- 4. USER FILES TABLE (The Logical Metadata Layer)
-- The files displayed in a user's vault. Multiple user_files can point to the
-- same physical file_contents row when content is identical.
-- =============================================================================
CREATE TABLE user_files (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    content_id UUID NOT NULL REFERENCES file_contents(id) ON DELETE RESTRICT,
    folder_id UUID REFERENCES folders(id) ON DELETE SET NULL,
    filename VARCHAR(255) NOT NULL,
    declared_mime_type VARCHAR(127) NOT NULL,
    actual_mime_type VARCHAR(127) NOT NULL,
    file_size_bytes BIGINT NOT NULL CONSTRAINT chk_user_files_size CHECK (file_size_bytes >= 0),
    visibility VARCHAR(20) NOT NULL DEFAULT 'PRIVATE' 
        CONSTRAINT chk_user_files_visibility CHECK (visibility IN ('PRIVATE', 'PUBLIC', 'SHARED')),
    download_count BIGINT NOT NULL DEFAULT 0 
        CONSTRAINT chk_user_files_downloads CHECK (download_count >= 0),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_user_files_user_id ON user_files(user_id);
CREATE INDEX idx_user_files_content_id ON user_files(content_id);
CREATE INDEX idx_user_files_folder_id ON user_files(folder_id);
CREATE INDEX idx_user_files_visibility ON user_files(visibility);
CREATE INDEX idx_user_files_created_at ON user_files(created_at);
CREATE INDEX idx_user_files_search ON user_files(user_id, filename);

-- =============================================================================
-- 5. FILE SHARES TABLE
-- Granular access grants allowing users to share specific files with other users.
-- =============================================================================
CREATE TABLE file_shares (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    file_id UUID NOT NULL REFERENCES user_files(id) ON DELETE CASCADE,
    shared_with_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    permission VARCHAR(20) NOT NULL DEFAULT 'READ' 
        CONSTRAINT chk_file_shares_perm CHECK (permission IN ('READ', 'DOWNLOAD')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_file_shares_file_user UNIQUE (file_id, shared_with_user_id)
);

CREATE INDEX idx_file_shares_file_id ON file_shares(file_id);
CREATE INDEX idx_file_shares_shared_with ON file_shares(shared_with_user_id);

-- =============================================================================
-- 6. FILE TAGS TABLE
-- Flexible tagging for multi-criteria search and classification.
-- =============================================================================
CREATE TABLE file_tags (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    file_id UUID NOT NULL REFERENCES user_files(id) ON DELETE CASCADE,
    tag_name VARCHAR(50) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_file_tags_file_tag UNIQUE (file_id, tag_name)
);

CREATE INDEX idx_file_tags_file_id ON file_tags(file_id);
CREATE INDEX idx_file_tags_tag_name ON file_tags(tag_name);

-- =============================================================================
-- 7. AUDIT LOGS TABLE
-- Non-repudiation audit trail for enterprise security and compliance.
-- =============================================================================
CREATE TABLE audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    action VARCHAR(50) NOT NULL,
    file_id UUID, -- Kept independent so history remains even if logical file is deleted
    details TEXT,
    ip_address VARCHAR(45),
    timestamp TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_audit_logs_user_id ON audit_logs(user_id);
CREATE INDEX idx_audit_logs_action ON audit_logs(action);
CREATE INDEX idx_audit_logs_timestamp ON audit_logs(timestamp);