package com.filevault.modules.file.repository;

import com.filevault.modules.file.entity.Folder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for the {@link Folder} hierarchical directory
 * entity.
 *
 * <p>
 * Provides tenant-isolated queries for navigating nested folder trees, listing
 * root and child directories in alphabetical order, and enforcing unique
 * sibling
 * folder names before database insertion.
 */
@Repository
public interface FolderRepository extends JpaRepository<Folder, UUID> {

    /**
     * Finds a specific folder by its unique identifier and owning user ID.
     *
     * <p>
     * Enforces multi-tenant security isolation by ensuring a user cannot view,
     * rename, or delete another user's folder.
     *
     * @param id     the unique identifier of the folder
     * @param userId the unique identifier of the owning user
     * @return an {@link Optional} containing the folder if found and owned by the
     *         user; empty otherwise
     */
    Optional<Folder> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Retrieves all top-level (root) folders owned by a user, sorted alphabetically
     * by name.
     *
     * @param userId the unique identifier of the owning user
     * @return an alphabetically ordered list of root folders (where {@code parent}
     *         is null)
     */
    List<Folder> findByUserIdAndParentIsNullOrderByNameAsc(UUID userId);

    /**
     * Retrieves all direct child subfolders inside a specific parent folder, sorted
     * alphabetically.
     *
     * @param userId   the unique identifier of the owning user
     * @param parentId the unique identifier of the parent directory
     * @return an alphabetically ordered list of child subfolders
     */
    List<Folder> findByUserIdAndParentIdOrderByNameAsc(UUID userId, UUID parentId);

    /**
     * Checks whether a root-level folder with the given name already exists for
     * this user.
     *
     * @param userId the unique identifier of the owning user
     * @param name   the candidate folder name
     * @return {@code true} if a root folder with that name already exists;
     *         {@code false} otherwise
     */
    boolean existsByUserIdAndParentIsNullAndName(UUID userId, String name);

    /**
     * Checks whether a sibling folder with the given name already exists inside a
     * parent folder.
     *
     * @param userId   the unique identifier of the owning user
     * @param parentId the unique identifier of the parent directory
     * @param name     the candidate folder name
     * @return {@code true} if a sibling folder with that name already exists;
     *         {@code false} otherwise
     */
    boolean existsByUserIdAndParentIdAndName(UUID userId, UUID parentId, String name);

    /**
     * Retrieves all folders owned by a specific user regardless of nesting depth.
     *
     * @param userId the unique identifier of the owning user
     * @return a list of all folders belonging to the user
     */
    List<Folder> findByUserId(UUID userId);
}