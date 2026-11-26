package com.filevault.modules.file.repository;

import com.filevault.modules.file.entity.UserFile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for the {@link UserFile} logical metadata entity.
 *
 * <p>
 * Extends both {@link JpaRepository} for standard CRUD operations and
 * {@link JpaSpecificationExecutor} for dynamic multi-criteria search and
 * filtering.
 *
 * <p>
 * Enforces multi-tenant security boundaries by scoping file lookups to the
 * authenticated user ID, preventing Insecure Direct Object Reference (IDOR)
 * attacks.
 */
@Repository
public interface UserFileRepository extends JpaRepository<UserFile, UUID>, JpaSpecificationExecutor<UserFile> {

    /**
     * Finds a specific user file by its unique identifier and owning user ID.
     *
     * <p>
     * Enforces tenant isolation by guaranteeing that a user cannot retrieve
     * or modify a file owned by another user.
     *
     * @param id     the unique identifier of the file
     * @param userId the unique identifier of the owning user
     * @return an {@link Optional} containing the file if found and owned by the
     *         user; empty otherwise
     */
    Optional<UserFile> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Retrieves all logical files located inside a specific folder for a given
     * user.
     *
     * @param userId   the unique identifier of the owning user
     * @param folderId the unique identifier of the parent folder
     * @return a list of user files residing in the specified folder
     */
    List<UserFile> findByUserIdAndFolderId(UUID userId, UUID folderId);

    /**
     * Retrieves all logical files located in the root directory (where folder is
     * null) for a given user.
     *
     * @param userId the unique identifier of the owning user
     * @return a list of user files residing at the root level of the user's vault
     */
    List<UserFile> findByUserIdAndFolderIsNull(UUID userId);

    /**
     * Checks if a file with the identical name already exists inside a specific
     * folder for a user.
     *
     * @param userId   the unique identifier of the owning user
     * @param folderId the unique identifier of the target folder
     * @param filename the desired filename to check
     * @return {@code true} if a duplicate filename exists in that folder;
     *         {@code false} otherwise
     */
    boolean existsByUserIdAndFolderIdAndFilename(UUID userId, UUID folderId, String filename);

    /**
     * Checks if a file with the identical name already exists in the root directory
     * for a user.
     *
     * @param userId   the unique identifier of the owning user
     * @param filename the desired filename to check
     * @return {@code true} if a duplicate filename exists at root; {@code false}
     *         otherwise
     */
    boolean existsByUserIdAndFolderIsNullAndFilename(UUID userId, String filename);

    /**
     * Finds all user file references pointing to a specific physical
     * {@link com.filevault.modules.file.entity.FileContent} blob.
     *
     * <p>
     * Used to verify active reference dependencies before content pruning.
     *
     * @param contentId the unique identifier of the physical file content
     * @return a list of user files pointing to this physical blob
     */
    List<UserFile> findByContentId(UUID contentId);

    /**
     * Calculates the cumulative logical storage in bytes consumed by all files
     * owned by a user.
     *
     * <p>
     * Uses {@code COALESCE} to guarantee that a user with zero files returns
     * {@code 0L} rather than {@code null}.
     *
     * @param userId the unique identifier of the user
     * @return total logical bytes stored across all files owned by this user
     */
    @Query("SELECT COALESCE(SUM(uf.fileSizeBytes), 0L) FROM UserFile uf WHERE uf.user.id = :userId")
    Long sumFileSizeBytesByUserId(@Param("userId") UUID userId);

    /**
     * Returns the total count of files uploaded by a specific user.
     *
     * @param userId the unique identifier of the user
     * @return total number of logical files owned by the user
     */
    long countByUserId(UUID userId);

    /**
     * Searches for files owned by a user whose filename contains the given keyword
     * (case-insensitive).
     *
     * @param userId   the unique identifier of the owning user
     * @param filename the keyword substring to search for
     * @return a list of user files matching the name query
     */
    List<UserFile> findByUserIdAndFilenameContainingIgnoreCase(UUID userId, String filename);
}