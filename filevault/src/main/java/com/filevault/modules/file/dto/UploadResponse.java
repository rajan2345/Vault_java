package com.filevault.modules.file.dto;

import com.filevault.modules.file.entity.UserFile;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * Data Transfer Object (DTO) returned upon successful file upload.
 *
 * <p>
 * Bundles the newly created {@link FileResponse} metadata alongside
 * Content-Addressable
 * Storage (CAS) deduplication metrics, informing the client whether an existing
 * physical
 * blob was reused and how much physical disk space was saved.
 */
@Getter
@Builder
@AllArgsConstructor
public class UploadResponse {

    /** Sanitized metadata for the newly created logical user file. */
    private final FileResponse file;

    /**
     * {@code true} if identical content already existed in CAS (zero disk bytes
     * written).
     */
    private final boolean deduplicated;

    /**
     * Number of physical disk bytes saved by deduplication ({@code 0L} for unique
     * uploads).
     */
    private final long bytesSaved;

    /**
     * Human-readable summary explaining whether a new blob was stored or
     * deduplicated.
     */
    private final String deduplicationNote;

    /**
     * Static factory method building an {@link UploadResponse} from a persisted
     * {@link UserFile}.
     *
     * @param userFile     the newly persisted logical file entity
     * @param deduplicated {@code true} if an existing physical {@code FileContent}
     *                     blob was reused
     * @return a populated {@link UploadResponse} ready for JSON serialization
     */
    public static UploadResponse of(UserFile userFile, boolean deduplicated) {
        long saved = deduplicated ? userFile.getFileSizeBytes() : 0L;
        String note = deduplicated
                ? "Duplicate content detected — reused existing CAS blob (0 new bytes written to disk)."
                : "Unique content stored as a new CAS blob on disk.";

        return UploadResponse.builder()
                .file(FileResponse.fromEntity(userFile))
                .deduplicated(deduplicated)
                .bytesSaved(saved)
                .deduplicationNote(note)
                .build();
    }
}