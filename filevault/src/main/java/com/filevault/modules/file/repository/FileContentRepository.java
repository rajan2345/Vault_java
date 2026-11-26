package com.filevault.modules.file.repository;

import com.filevault.modules.file.entity.FileContent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for the {@link FileContent} physical storage
 * entity.
 *
 * <p>
 * Serves as the database access engine for Content-Addressable Storage (CAS)
 * operations,
 * providing fast SHA-256 hash lookups backed by the PostgreSQL unique index
 * {@code idx_file_contents_hash}.
 *
 * <p>
 * Key capabilities:
 * <ul>
 * <li>Instant duplicate detection via {@link #findBySha256Hash(String)}.</li>
 * <li>Querying orphaned file blobs for background garbage collection via
 * {@link #findByReferenceCount(Integer)}.</li>
 * <li>System-wide physical disk storage aggregation via
 * {@link #getTotalPhysicalStorageBytes()}.</li>
 * </ul>
 */
@Repository
public interface FileContentRepository extends JpaRepository<FileContent, UUID> {

    /**
     * Looks up an existing physical file content record by its cryptographic
     * SHA-256 checksum.
     *
     * <p>
     * Used during file upload to determine whether the incoming binary payload is
     * identical
     * to a pre-existing blob, enabling zero-byte disk writes via CAS deduplication.
     *
     * @param sha256Hash the 64-character hexadecimal SHA-256 digest
     * @return an {@link Optional} containing the matching {@link FileContent}, or
     *         empty if not found
     */
    Optional<FileContent> findBySha256Hash(String sha256Hash);

    /**
     * Checks whether any physical file content exists with the specified SHA-256
     * checksum.
     *
     * @param sha256Hash the 64-character hexadecimal SHA-256 digest
     * @return {@code true} if a record exists with the hash; {@code false}
     *         otherwise
     */
    boolean existsBySha256Hash(String sha256Hash);

    /**
     * Retrieves all physical file records that have a specific reference count.
     *
     * <p>
     * Primarily utilized by background maintenance routines to identify orphaned
     * blobs
     * (where {@code referenceCount == 0}) eligible for physical disk deletion.
     *
     * @param referenceCount the target reference count (typically 0)
     * @return a list of physical file records matching the count criteria
     */
    List<FileContent> findByReferenceCount(Integer referenceCount);

    /**
     * Aggregates the cumulative physical storage consumed across all deduplicated
     * files in the vault.
     *
     * <p>
     * Uses {@code COALESCE} to guarantee that an empty database returns {@code 0L}
     * rather than {@code null}.
     *
     * @return the total physical disk storage in bytes currently consumed by all
     *         unique blobs
     */
    @Query("SELECT COALESCE(SUM(fc.fileSizeBytes), 0L) FROM FileContent fc")
    Long getTotalPhysicalStorageBytes();
}