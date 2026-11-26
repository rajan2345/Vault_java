package com.filevault.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when an uploaded file would cause the user to exceed their
 * allocated storage quota (default: 10 MB per user specification).
 *
 * <p>
 * Maps to HTTP {@code 400 Bad Request}. Captures the user's total quota limit,
 * currently consumed bytes, and the incoming file size so clients can display
 * exact storage diagnostics and progress indicators.
 *
 * <p>
 * Example message generated:
 * 
 * <pre>
 * "Storage quota exceeded. Quota: 10.00 MB, Used: 8.50 MB, Attempted: 2.50 MB. Additional space required: 1.00 MB."
 * </pre>
 */
@Getter
public class StorageQuotaExceededException extends AppException {

    /** The maximum storage quota allowed for the user, in bytes. */
    private final long quotaBytes;

    /**
     * The total amount of storage already consumed by the user's files, in bytes.
     */
    private final long usedStorageBytes;

    /** The size of the incoming file that triggered the quota breach, in bytes. */
    private final long attemptedFileSizeBytes;

    /**
     * Constructs an exception with an explicit custom error message and zeroed
     * metric fields.
     *
     * @param message a custom error description
     */
    public StorageQuotaExceededException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
        this.quotaBytes = 0;
        this.usedStorageBytes = 0;
        this.attemptedFileSizeBytes = 0;
    }

    /**
     * Constructs a detailed exception with exact quota metrics, automatically
     * formatting a human-readable diagnostic message in megabytes (MB).
     *
     * @param quotaBytes             the user's maximum quota in bytes
     * @param usedStorageBytes       the user's currently used storage in bytes
     * @param attemptedFileSizeBytes the size of the file being uploaded in bytes
     */
    public StorageQuotaExceededException(long quotaBytes, long usedStorageBytes, long attemptedFileSizeBytes) {
        super(formatErrorMessage(quotaBytes, usedStorageBytes, attemptedFileSizeBytes), HttpStatus.BAD_REQUEST);
        this.quotaBytes = quotaBytes;
        this.usedStorageBytes = usedStorageBytes;
        this.attemptedFileSizeBytes = attemptedFileSizeBytes;
    }

    /**
     * Helper method to format human-readable error messages with megabyte
     * conversions.
     *
     * @param quota     the user's maximum quota in bytes
     * @param used      the user's currently used storage in bytes
     * @param attempted the size of the incoming file in bytes
     * @return a formatted error message string
     */
    private static String formatErrorMessage(long quota, long used, long attempted) {
        double bytesInMb = 1024.0 * 1024.0;
        double quotaMb = quota / bytesInMb;
        double usedMb = used / bytesInMb;
        double attemptedMb = attempted / bytesInMb;
        double requiredMb = ((used + attempted) - quota) / bytesInMb;

        return String.format(
                "Storage quota exceeded. Quota: %.2f MB, Used: %.2f MB, Attempted: %.2f MB. Additional space required: %.2f MB.",
                quotaMb, usedMb, attemptedMb, Math.max(0.0, requiredMb));
    }
}