package com.filevault.modules.file.dto;

import com.filevault.modules.file.entity.FileVisibility;
import com.filevault.modules.file.entity.UserFile;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

/**
 * Data Transfer Object (DTO) representing sanitized logical file metadata for
 * API responses.
 *
 * <p>
 * Flattens relevant fields from {@link UserFile}, its physical
 * {@code FileContent}
 * (SHA-256 hash), and its enclosing {@code Folder} without exposing internal
 * JPA entity
 * graphs or triggering lazy-loading serialization errors.
 */
@Getter
@Builder
@AllArgsConstructor
public class FileResponse {

    /** Unique identifier of the logical user file. */
    private final UUID id;

    /** Human-readable filename chosen by the user. */
    private final String filename;

    /** MIME type declared by the client during upload. */
    private final String declaredMimeType;

    /** Verified MIME type detected via Apache Tika magic-byte inspection. */
    private final String actualMimeType;

    /** Size of the file in bytes. */
    private final Long fileSizeBytes;

    /**
     * 64-character SHA-256 cryptographic digest of the underlying physical content.
     */
    private final String sha256Hash;

    /** Access-control visibility scope (PRIVATE, PUBLIC, SHARED). */
    private final FileVisibility visibility;

    /** Cumulative number of times this file has been downloaded. */
    private final Long downloadCount;

    /**
     * UUID of the parent folder, or {@code null} if the file resides in the root
     * directory.
     */
    private final UUID folderId;

    /**
     * Name of the parent folder, or {@code null} if the file resides in the root
     * directory.
     */
    private final String folderName;

    /** Timestamp when this file was first uploaded. */
    private final Instant createdAt;

    /** Timestamp when this file's metadata was last modified. */
    private final Instant updatedAt;

    /**
     * Static factory method converting a {@link UserFile} JPA entity into a safe
     * {@link FileResponse} DTO.
     *
     * @param userFile the persistent {@link UserFile} entity to transform
     * @return a populated {@link FileResponse} ready for JSON serialization
     */
    public static FileResponse fromEntity(UserFile userFile) {
        return FileResponse.builder()
                .id(userFile.getId())
                .filename(userFile.getFilename())
                .declaredMimeType(userFile.getDeclaredMimeType())
                .actualMimeType(userFile.getActualMimeType())
                .fileSizeBytes(userFile.getFileSizeBytes())
                .sha256Hash(userFile.getContent().getSha256Hash())
                .visibility(userFile.getVisibility())
                .downloadCount(userFile.getDownloadCount())
                .folderId(userFile.getFolder() != null ? userFile.getFolder().getId() : null)
                .folderName(userFile.getFolder() != null ? userFile.getFolder().getName() : null)
                .createdAt(userFile.getCreatedAt())
                .updatedAt(userFile.getUpdatedAt())
                .build();
    }
}