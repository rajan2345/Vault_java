package com.filevault.modules.user.repository;

import com.filevault.modules.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link User} entity database operations.
 *
 * <p>
 * Provides automated CRUD operations and derived SQL queries against the
 * {@code users} table in PostgreSQL.
 *
 * <p>
 * Supports authentication workflows, uniqueness verification during
 * registration,
 * and account profile lookups.
 */
@Repository
public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * Retrieves a user entity by their unique username.
     *
     * <p>
     * Used during JWT authentication, login credential validation, and security
     * principal loading.
     *
     * @param username the unique username to search for
     * @return an {@link Optional} containing the user if found, or empty if no
     *         matching record exists
     */
    Optional<User> findByUsername(String username);

    /**
     * Retrieves a user entity by their unique email address.
     *
     * <p>
     * Used during account recovery, invitations, and file share lookups.
     *
     * @param email the unique email address to search for
     * @return an {@link Optional} containing the user if found, or empty if no
     *         matching record exists
     */
    Optional<User> findByEmail(String email);

    /**
     * Checks whether an account with the specified username already exists.
     *
     * <p>
     * Executes an optimized SQL {@code COUNT} existence query to validate
     * registration requests
     * without loading full user entity state into memory.
     *
     * @param username the username to check for collisions
     * @return {@code true} if a user already exists with this username,
     *         {@code false} otherwise
     */
    boolean existsByUsername(String username);

    /**
     * Checks whether an account with the specified email address already exists.
     *
     * <p>
     * Executes an optimized SQL {@code COUNT} existence query to prevent duplicate
     * email registrations.
     *
     * @param email the email address to check for collisions
     * @return {@code true} if a user already exists with this email address,
     *         {@code false} otherwise
     */
    boolean existsByEmail(String email);
}