package com.filevault.modules.file.repository;

import com.filevault.modules.file.entity.FileVisibility;
import com.filevault.modules.file.entity.UserFile;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Dynamic JPA Criteria API specification builder for filtering {@link UserFile}
 * records.
 *
 * <p>
 * Solves the combinatorial explosion problem of fixed Spring Data query methods
 * by
 * dynamically assembling SQL {@code WHERE} predicates at runtime based on
 * whichever
 * optional search criteria the caller supplies.
 *
 * <p>
 * Used in conjunction with
 * {@link UserFileRepository#findAll(Specification, org.springframework.data.domain.Pageable)}
 * to support paginated, multi-attribute file search.
 */
public final class UserFileSpecification {

    /**
     * Private constructor to prevent instantiation of this stateless utility class.
     */
    private UserFileSpecification() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * Builds a dynamic {@link Specification} combining all non-null filter criteria
     * with SQL {@code AND}.
     *
     * @param userId        the owning user's UUID (enforces tenant isolation when
     *                      provided)
     * @param filename      optional case-insensitive substring to match against
     *                      filenames
     * @param mimeType      optional MIME type or prefix (e.g., "image/" or
     *                      "application/pdf")
     * @param visibility    optional access-control visibility filter (PRIVATE,
     *                      PUBLIC, SHARED)
     * @param folderId      optional parent folder UUID to restrict results to a
     *                      specific directory
     * @param minSize       optional minimum file size in bytes (inclusive)
     * @param maxSize       optional maximum file size in bytes (inclusive)
     * @param createdAfter  optional lower bound upload timestamp (inclusive)
     * @param createdBefore optional upper bound upload timestamp (inclusive)
     * @return a composed {@link Specification} ready for execution by
     *         {@link UserFileRepository}
     */
    public static Specification<UserFile> withFilters(
            UUID userId,
            String filename,
            String mimeType,
            FileVisibility visibility,
            UUID folderId,
            Long minSize,
            Long maxSize,
            Instant createdAfter,
            Instant createdBefore) {
        // Lambda implementing Specification.toPredicate(root, query, criteriaBuilder)
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // 1. Tenant isolation: restrict results to the authenticated user's files
            if (userId != null) {
                predicates.add(cb.equal(root.get("user").get("id"), userId));
            }

            // 2. Case-insensitive partial filename match: LOWER(filename) LIKE '%keyword%'
            if (filename != null && !filename.isBlank()) {
                String pattern = "%" + filename.trim().toLowerCase() + "%";
                predicates.add(cb.like(cb.lower(root.get("filename")), pattern));
            }

            // 3. MIME type prefix/exact match against verified magic-byte MIME type
            if (mimeType != null && !mimeType.isBlank()) {
                String mimePattern = mimeType.trim().toLowerCase() + "%";
                predicates.add(cb.like(cb.lower(root.get("actualMimeType")), mimePattern));
            }

            // 4. Exact visibility enum match (PRIVATE, PUBLIC, SHARED)
            if (visibility != null) {
                predicates.add(cb.equal(root.get("visibility"), visibility));
            }

            // 5. Optional directory scope filter
            if (folderId != null) {
                predicates.add(cb.equal(root.get("folder").get("id"), folderId));
            }

            // 6. Minimum file size filter (>= minSize)
            if (minSize != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("fileSizeBytes"), minSize));
            }

            // 7. Maximum file size filter (<= maxSize)
            if (maxSize != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("fileSizeBytes"), maxSize));
            }

            // 8. Upload date lower bound (>= createdAfter)
            if (createdAfter != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), createdAfter));
            }

            // 9. Upload date upper bound (<= createdBefore)
            if (createdBefore != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), createdBefore));
            }

            // Combine all active predicates with SQL AND
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}