package com.filevault.modules.file.dto;

import com.filevault.modules.file.entity.FileVisibility;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Data Transfer Object (DTO) encapsulating optional multi-attribute search and
 * filter criteria.
 *
 * <p>
 * Bound automatically by Spring MVC from HTTP URL query parameters on the file
 * search
 * endpoint (e.g., {@code GET /api/v1/files/search?filename=tax&minSize=1024})
 * and passed
 * to {@code UserFileSpecification} to assemble dynamic SQL {@code WHERE}
 * predicates.
 *
 * <p>
 * All fields are optional; {@code null} or blank values are ignored during
 * filtering.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FileSearchCriteria {

    /** Optional case-insensitive substring to match against filenames. */
    private String filename;

    /** Optional exact MIME type or prefix (e.g., "image/" or "application/pdf"). */
    private String mimeType;

    /** Optional access-control visibility filter (PRIVATE, PUBLIC, SHARED). */
    private FileVisibility visibility;

    /** Optional parent folder UUID to restrict results to a specific directory. */
    private UUID folderId;

    /** Optional minimum file size in bytes (inclusive; cannot be negative). */
    @Min(value = 0, message = "Minimum file size cannot be negative")
    private Long minSize;

    /** Optional maximum file size in bytes (inclusive; cannot be negative). */
    @Min(value = 0, message = "Maximum file size cannot be negative")
    private Long maxSize;

    /**
     * Optional lower bound upload timestamp in UTC (ISO-8601 format, inclusive).
     */
    private Instant createdAfter;

    /**
     * Optional upper bound upload timestamp in UTC (ISO-8601 format, inclusive).
     */
    private Instant createdBefore;
}