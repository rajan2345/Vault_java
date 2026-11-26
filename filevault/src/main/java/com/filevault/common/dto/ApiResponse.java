package com.filevault.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * Universal API response envelope.
 *
 * <p>
 * Every REST endpoint in this application returns its data wrapped inside
 * this structure, guaranteeing a consistent JSON contract for all consumers.
 *
 * <p>
 * JSON shape:
 * 
 * <pre>
 * {
 *   "success": true | false,
 *   "message": "Human-readable description",
 *   "data":    { ... } | [ ... ] | null
 * }
 * </pre>
 *
 * @param <T> the type of payload carried in the {@code data} field
 */
@Getter
@AllArgsConstructor
@Builder
public class ApiResponse<T> {

    /** Whether the operation completed successfully. */
    private final boolean success;

    /** A human-readable message describing the result. */
    private final String message;

    /** The response payload — can be any object, list, or null. */
    private final T data;

    /**
     * Factory method for successful responses carrying data.
     *
     * @param data    the payload to return
     * @param message a human-readable success description
     * @param <T>     the type of the payload
     * @return a pre-built success envelope
     */
    public static <T> ApiResponse<T> success(T data, String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .message(message)
                .data(data)
                .build();
    }

    /**
     * Factory method for error responses (no data payload).
     *
     * @param message a human-readable error description
     * @param <T>     the type parameter (always {@code Void} in practice)
     * @return a pre-built error envelope
     */
    public static <T> ApiResponse<T> error(String message) {
        return ApiResponse.<T>builder()
                .success(false)
                .message(message)
                .data(null)
                .build();
    }
}