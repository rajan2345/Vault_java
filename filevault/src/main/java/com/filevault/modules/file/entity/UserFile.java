package com.filevault.modules.file.entity;

import com.filevault.modules.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA Entity mapping the {@code user_files} relational table.
 *
 * <p>
 * Represents the user-facing logical metadata record for a file within the
 * vault.
 * Acts as the bridge between user ownership, folder organization, access
 * control,
 * and the physical Content-Addressable Storage (CAS) layer:
 * <ul>
 * <li>{@link #user}: the account owning this logical file reference.</li>
 * <li>{@link #content}: the immutable physical binary blob
 * ({@link FileContent}) stored on disk.</li>
 * <li>{@link #folder}: the optional directory location ({@link Folder}) holding
 * this file.</li>
 * <li>{@link #visibility}: the access-control scope
 * ({@link FileVisibility}).</li>
 * </ul>
 *
 * <p>
 * Stores both the client-declared MIME type and the cryptographically verified
 * magic-byte MIME type (via Apache Tika) to protect against file extension
 * spoofing attacks.
 */
@Entity
@Table(name = "user_files")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserFile {

    /** Globally unique identifier generated automatically via random UUID. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    /**
     * The user account that uploaded and owns this logical file reference.
     * Deleting the user automatically cascades and deletes all associated user
     * files.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /**
     * The underlying immutable physical binary payload in Content-Addressable
     * Storage.
     * Deletion is restricted (ON DELETE RESTRICT) if active user references still
     * point to it.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "content_id", nullable = false)
    private FileContent content;

    /**
     * The directory folder containing this file.
     * Evaluates to {@code null} if the file resides at the root level of the user's
     * vault.
     * If the folder is deleted, the file is preserved and moves to root (ON DELETE
     * SET NULL).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "folder_id")
    private Folder folder;

    /** Original human-readable filename chosen by the user (max 255 characters). */
    @Column(name = "filename", nullable = false, length = 255)
    private String filename;

    /** MIME type declared by the client HTTP upload header (e.g., "image/jpeg"). */
    @Column(name = "declared_mime_type", nullable = false, length = 127)
    private String declaredMimeType;

    /**
     * Cryptographically verified MIME type detected via Apache Tika binary magic
     * bytes.
     */
    @Column(name = "actual_mime_type", nullable = false, length = 127)
    private String actualMimeType;

    /** Size of the file in bytes, matching the physical blob size. */
    @Column(name = "file_size_bytes", nullable = false)
    private Long fileSizeBytes;

    /**
     * Access control visibility scope (PRIVATE, PUBLIC, SHARED).
     * Defaults to {@link FileVisibility#PRIVATE} upon creation.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, length = 20)
    @Builder.Default
    private FileVisibility visibility = FileVisibility.PRIVATE;

    /** Total cumulative count of times this file has been downloaded. */
    @Builder.Default
    @Column(name = "download_count", nullable = false)
    private Long downloadCount = 0L;

    /** Immutable audit timestamp recording when this file was first uploaded. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Audit timestamp recording when file metadata (e.g., filename, folder) was
     * last updated.
     */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * Atomically increments the cumulative download counter by one.
     */
    public void incrementDownloadCount() {
        this.downloadCount++;
    }
}