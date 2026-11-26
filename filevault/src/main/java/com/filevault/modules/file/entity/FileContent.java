package com.filevault.modules.file.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA Entity representing the physical file storage layer in
 * Content-Addressable Storage (CAS).
 *
 * <p>
 * Maps to the {@code file_contents} relational table defined in
 * {@code V1__initial_schema.sql}.
 *
 * <p>
 * Key architectural properties:
 * <ul>
 * <li><b>Content-Addressed</b>: Each physical file is uniquely identified and
 * indexed by the
 * cryptographic SHA-256 hash of its binary payload, preventing duplicate blobs
 * on disk.</li>
 * <li><b>Decoupled from Metadata</b>: Does not store user-facing filenames or
 * ownership;
 * multiple logical files ({@code UserFile}) can point to a single physical
 * {@code FileContent}.</li>
 * <li><b>Reference Counted</b>: Maintains a {@code referenceCount} tracking how
 * many logical user files
 * depend on this physical content. When the count reaches zero, the underlying
 * blob can be safely pruned.</li>
 * </ul>
 */
@Entity
@Table(name = "file_contents")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FileContent {

    /** Globally unique identifier generated automatically via random UUID. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    /**
     * 64-character hexadecimal SHA-256 cryptographic digest of the file's raw
     * bytes.
     */
    @Column(name = "sha256_hash", nullable = false, unique = true, length = 64)
    private String sha256Hash;

    /** Physical size of the binary payload in bytes. */
    @Column(name = "file_size_bytes", nullable = false)
    private Long fileSizeBytes;

    /**
     * Absolute or relative filesystem path where the physical binary blob is stored
     * on disk.
     */
    @Column(name = "storage_path", nullable = false, length = 512)
    private String storagePath;

    /**
     * Number of logical user files referencing this physical blob.
     * Starts at 1 when first uploaded. Incremented on deduplicated uploads,
     * decremented on deletions.
     */
    @Builder.Default
    @Column(name = "reference_count", nullable = false)
    private Integer referenceCount = 1;

    /**
     * Immutable audit timestamp recording when this physical file blob was first
     * persisted.
     */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Increments the active reference count by one when a duplicate file upload is
     * detected.
     */
    public void incrementRefCount() {
        this.referenceCount++;
    }

    /**
     * Decrements the active reference count by one when a user deletes their
     * logical file pointer.
     *
     * @throws IllegalStateException if called when reference count is already zero
     *                               or negative
     */
    public void decrementRefCount() {
        if (this.referenceCount <= 0) {
            throw new IllegalStateException("Cannot decrement reference count below zero for hash: " + this.sha256Hash);
        }
        this.referenceCount--;
    }
}