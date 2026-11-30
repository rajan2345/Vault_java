package com.filevault.modules.share.repository;

import com.filevault.modules.share.entity.FileShare;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for the {@link FileShare} access-grant entity.
 *
 * <p>
 * Supports bidirectional lookups (files shared *by* an owner and files shared
 * *with*
 * a recipient), permission verification, share revocation, and active-share
 * existence checks.
 */
@Repository
public interface FileShareRepository extends JpaRepository<FileShare, UUID> {

    /**
     * Looks up a specific share grant between a file and a recipient user.
     *
     * <p>
     * Used both to verify whether a recipient has access (and what permission
     * level)
     * and to update an existing share's permission without violating the unique
     * constraint.
     *
     * @param fileId           the UUID of the shared file
     * @param sharedWithUserId the UUID of the recipient user
     * @return an {@link Optional} containing the {@link FileShare} if one exists;
     *         empty otherwise
     */
    Optional<FileShare> findByFileIdAndSharedWithUserId(UUID fileId, UUID sharedWithUserId);

    /**
     * Lists all active share grants created for a specific file.
     *
     * @param fileId the UUID of the shared file
     * @return list of {@link FileShare} records showing every recipient and their
     *         permission
     */
    List<FileShare> findByFileId(UUID fileId);

    /**
     * Lists all files shared with a specific recipient user ("Shared With Me"
     * view).
     *
     * @param sharedWithUserId the UUID of the recipient user
     * @return list of {@link FileShare} records granted to this user
     */
    List<FileShare> findBySharedWithUserId(UUID sharedWithUserId);

    /**
     * Revokes a specific user's access to a file.
     *
     * @param fileId           the UUID of the shared file
     * @param sharedWithUserId the UUID of the recipient whose access is being
     *                         revoked
     */
    void deleteByFileIdAndSharedWithUserId(UUID fileId, UUID sharedWithUserId);

    /**
     * Checks whether any explicit share grants still exist for a given file.
     *
     * @param fileId the UUID of the file to check
     * @return {@code true} if at least one user share still exists; {@code false}
     *         otherwise
     */
    boolean existsByFileId(UUID fileId);
}