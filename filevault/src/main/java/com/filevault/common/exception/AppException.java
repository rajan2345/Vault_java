package com.filevault.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base exception for all business-rule violations in the File Vault
 * application.
 *
 * <p>
 * Every custom exception in this project extends {@code AppException},
 * inheriting:
 * <ul>
 * <li>A human-readable error {@code message} (from
 * {@link RuntimeException}).</li>
 * <li>An {@link HttpStatus} that tells the global exception handler which
 * HTTP status code to return to the client.</li>
 * </ul>
 *
 * <p>
 * Extends {@link RuntimeException} (unchecked) so that service and controller
 * methods remain clean — no {@code try/catch} or {@code throws} declarations
 * needed.
 * All instances are caught centrally by {@code GlobalExceptionHandler}.
 *
 * <p>
 * Exception hierarchy:
 * 
 * <pre>
 * RuntimeException
 *   └── AppException
 *         ├── ResourceNotFoundException     → 404
 *         ├── StorageQuotaExceededException  → 400
 *         ├── InvalidFileException           → 400
 *         └── RateLimitExceededException     → 429
 * </pre>
 */
@Getter
public class AppException extends RuntimeException {

    /**
     * The HTTP status code this exception maps to.
     * <p>
     * Used by {@code GlobalExceptionHandler} to set the response status
     * (e.g., 404 for not found, 429 for rate limit exceeded).
     */
    private final HttpStatus status;

    /**
     * Creates a new business exception with a message and HTTP status.
     *
     * @param message a human-readable description of what went wrong
     * @param status  the HTTP status code to return to the client
     */
    public AppException(String message, HttpStatus status) {
        super(message);
        this.status = status;
    }
}