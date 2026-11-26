package com.filevault.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a requested domain entity or resource cannot be found.
 *
 * <p>
 * Automatically maps to HTTP {@code 404 Not Found}. Used across all modules
 * (Files, Folders, Users, Shares) when a lookup by ID, hash, or username
 * returns empty
 * (e.g. via {@code Optional.orElseThrow()}).
 *
 * <p>
 * Example usage:
 * 
 * <pre>
 * UserFile file = fileRepository.findById(id)
 *         .orElseThrow(() -> new ResourceNotFoundException("UserFile", "id", id));
 * </pre>
 */
public class ResourceNotFoundException extends AppException {

    /**
     * Constructs a {@code ResourceNotFoundException} with an explicit error
     * message.
     *
     * @param message a human-readable description of what could not be found
     */
    public ResourceNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }

    /**
     * Constructs a standardized {@code ResourceNotFoundException} specifying
     * the entity name, search field, and search value.
     *
     * <p>
     * Produces formatted messages such as:
     * {@code "UserFile not found with id: 'c9b19f6a-...'"} or
     * {@code "User not found with username: 'alice'"}
     *
     * @param resourceName the name of the missing entity (e.g. "User", "UserFile",
     *                     "Folder")
     * @param fieldName    the lookup field (e.g. "id", "email", "sha256Hash")
     * @param fieldValue   the value searched for (accepts UUID, String, Long, etc.)
     */
    public ResourceNotFoundException(String resourceName, String fieldName, Object fieldValue) {
        super(String.format("%s not found with %s: '%s'", resourceName, fieldName, fieldValue), HttpStatus.NOT_FOUND);
    }
}