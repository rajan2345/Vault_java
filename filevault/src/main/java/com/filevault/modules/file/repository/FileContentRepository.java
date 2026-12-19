package com.filevault.modules.file.repository;

import com.filevault.modules.file.entity.FileContent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;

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

    /**
     * Atomically inserts a new CAS physical blob ({@code reference_count = 1}) or
     * increments {@code reference_count} by 1 if {@code sha256Hash} already exists.
     *
     * <p>
     * Uses PostgreSQL's native {@code ON CONFLICT ... DO UPDATE ... RETURNING}
     * to eliminate simultaneous-upload {@code DataIntegrityViolationException}
     * races
     * and Java read-modify-write lost updates across multiple app instances.
     *
     * @param id            UUID to assign if inserting a brand-new row
     * @param sha256Hash    the 64-character hexadecimal SHA-256 digest
     * @param fileSizeBytes physical size of the blob in bytes
     * @param storagePath   sharded relative storage path (e.g.
     *                      {@code ab/cd/abcdef...})
     * @return resulting {@code reference_count} ({@code 1} = new insert, {@code >1}
     *         = CAS hit)
     */
    @Query(value = """
            INSERT INTO file_contents (id, sha256_hash, file_size_bytes, storage_path, reference_count, created_at)
            VALUES (:id, :sha256Hash, :fileSizeBytes, :storagePath, 1, CURRENT_TIMESTAMP)
            ON CONFLICT (sha256_hash)
            DO UPDATE SET reference_count = file_contents.reference_count + 1
            RETURNING reference_count
            """, nativeQuery = true)
    Integer upsertAndReturnRefCount(
            @Param("id") UUID id,
            @Param("sha256Hash") String sha256Hash,
            @Param("fileSizeBytes") long fileSizeBytes,
            @Param("storagePath") String storagePath);

    /**
     * Loads a {@link FileContent} row with a PostgreSQL
     * {@code SELECT ... FOR UPDATE}
     * pessimistic write lock so concurrent deletions and uploads on the same hash
     * are serialized safely until the transaction commits.
     *
     * @param id UUID of the {@link FileContent} row to lock
     * @return locked {@link FileContent} if present
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT fc FROM FileContent fc WHERE fc.id = :id")
    Optional<FileContent> findByIdForUpdate(@Param("id") UUID id);
}