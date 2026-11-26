package com.filevault.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when an uploaded file fails integrity, security, or format
 * validation.
 *
 * <p>
 * Maps to HTTP {@code 400 Bad Request}. Captures critical security details
 * when an upload is rejected due to:
 * <ul>
 * <li>MIME type masquerading (client-declared MIME differs from detected binary
 * magic bytes).</li>
 * <li>Empty or zero-byte file uploads.</li>
 * <li>Path traversal attacks or invalid control characters in filenames.</li>
 * <li>Corrupted or interrupted binary payload streams.</li>
 * </ul>
 *
 * <p>
 * Example message generated:
 * 
 * <pre>
 * "File 'malware.exe' failed validation: declared MIME 'image/png' does not match detected binary MIME 'application/x-dosexec'."
 * </pre>
 */
@Getter
public class InvalidFileException extends AppException {

    /** The name of the invalid or rejected file. */
    private final String filename;

    /** The MIME type declared by the client's multipart HTTP headers. */
    private final String declaredMimeType;

    /**
     * The actual MIME type detected via Apache Tika binary magic-byte inspection.
     */
    private final String actualMimeType;

    /**
     * The specific reason why the file was rejected (e.g., empty file, path
     * traversal).
     */
    private final String reason;

    /**
     * Constructs an exception with an explicit custom error message.
     *
     * @param message a custom error description
     */
    public InvalidFileException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
        this.filename = null;
        this.declaredMimeType = null;
        this.actualMimeType = null;
        this.reason = message;
    }

    /**
     * Constructs a specialized exception for MIME type spoofing/mismatch detection.
     *
     * @param filename         the name of the uploaded file
     * @param declaredMimeType the MIME type reported by the client headers
     * @param actualMimeType   the true MIME type detected by magic byte inspection
     */
    public InvalidFileException(String filename, String declaredMimeType, String actualMimeType) {
        super(
                String.format(
                        "File '%s' failed validation: declared MIME '%s' does not match detected binary MIME '%s'.",
                        filename, declaredMimeType, actualMimeType),
                HttpStatus.BAD_REQUEST);
        this.filename = filename;
        this.declaredMimeType = declaredMimeType;
        this.actualMimeType = actualMimeType;
        this.reason = "MIME type mismatch";
    }

    /**
     * Constructs an exception for structural file validation failures (e.g., empty
     * file, path traversal).
     *
     * @param filename the name of the rejected file
     * @param reason   the specific failure reason
     */
    public InvalidFileException(String filename, String reason) {
        super(String.format("File '%s' is invalid: %s.", filename, reason), HttpStatus.BAD_REQUEST);
        this.filename = filename;
        this.declaredMimeType = null;
        this.actualMimeType = null;
        this.reason = reason;
    }
}