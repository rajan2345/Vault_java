package com.filevault.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Structured error response following RFC 7807 (Problem Details) conventions.
 *
 * <p>
 * Used for all error responses that require rich diagnostic information:
 * validation failures (field-by-field errors), authentication errors,
 * resource conflicts, and unexpected server errors.
 *
 * <p>
 * JSON shape:
 * 
 * <pre>
 * {
 *   "status":           400,
 *   "error":            "Bad Request",
 *   "message":          "Validation failed",
 *   "path":             "/api/v1/auth/register",
 *   "timestamp":        "2026-11-07T16:00:00",
 *   "validationErrors": { "email": "Invalid format", "password": "Too short" }
 * }
 * </pre>
 *
 * <p>
 * For simple business errors without field details, use
 * {@link ApiResponse#error(String)} instead.
 */
@Getter
@AllArgsConstructor
@Builder
public class ErrorResponse {

    /** HTTP status code (e.g., 400, 401, 404, 409, 429, 500). */
    private final int status;

    /**
     * Short error category matching the HTTP reason phrase (e.g., "Bad Request").
     */
    private final String error;

    /** Detailed human-readable explanation of what went wrong. */
    private final String message;

    /** The URI path that triggered this error (e.g., "/api/v1/auth/register"). */
    private final String path;

    /** When the error occurred — essential for log correlation during incidents. */
    private final LocalDateTime timestamp;

    /**
     * Optional field-level validation errors.
     * <p>
     * Key = field name, Value = validation message.
     * <p>
     * Example:
     * {@code {"email": "Invalid format", "password": "Must be >= 8 chars"}}
     * <p>
     * Null when the error is not a validation failure.
     */
    private final Map<String, String> validationErrors;

    /**
     * Factory method for standard (non-validation) error responses.
     *
     * <p>
     * Automatically derives the error category from the HTTP status code
     * and sets the timestamp to the current moment.
     *
     * @param status  the HTTP status (e.g., {@code HttpStatus.NOT_FOUND})
     * @param message detailed error description
     * @param path    the request URI that caused the error
     * @return a fully built error response with no validation errors
     */
    public static ErrorResponse of(HttpStatus status, String message, String path) {
        return ErrorResponse.builder()
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(message)
                .path(path)
                .timestamp(LocalDateTime.now())
                .validationErrors(null)
                .build();
    }

    /**
     * Factory method specifically for validation errors (HTTP 400 Bad Request).
     *
     * <p>
     * Pre-sets the status to 400 and includes field-level error details
     * so frontends can highlight specific invalid form fields.
     *
     * @param message          summary of the validation failure
     * @param path             the request URI that caused the error
     * @param validationErrors map of field name → error message
     * @return a fully built validation error response
     */
    public static ErrorResponse ofValidation(String message, String path,
            Map<String, String> validationErrors) {
        return ErrorResponse.builder()
                .status(HttpStatus.BAD_REQUEST.value())
                .error(HttpStatus.BAD_REQUEST.getReasonPhrase())
                .message(message)
                .path(path)
                .timestamp(LocalDateTime.now())
                .validationErrors(validationErrors)
                .build();
    }
}