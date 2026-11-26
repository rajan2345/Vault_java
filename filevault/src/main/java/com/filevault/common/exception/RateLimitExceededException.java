package com.filevault.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a client exceeds the allowed request rate threshold.
 *
 * <p>
 * Maps to HTTP {@code 429 Too Many Requests} (per RFC 6585).
 * Designed for Bucket4j token bucket rate limiting (configured for 2
 * requests/second
 * in our project specification).
 *
 * <p>
 * Captures the {@code retryAfterSeconds} interval so that
 * {@code GlobalExceptionHandler}
 * can inject the standard HTTP {@code Retry-After} response header, informing
 * the
 * client exactly how long to wait before retrying.
 *
 * <p>
 * Example message generated:
 * 
 * <pre>
 * "Rate limit exceeded. Too many requests. Please wait 1 second(s) before retrying."
 * </pre>
 */
@Getter
public class RateLimitExceededException extends AppException {

    /** Number of seconds the client must wait before sending another request. */
    private final long retryAfterSeconds;

    /**
     * Constructs a {@code RateLimitExceededException} with an explicit custom
     * message
     * and a default 1-second retry interval.
     *
     * @param message a custom error description
     */
    public RateLimitExceededException(String message) {
        super(message, HttpStatus.TOO_MANY_REQUESTS);
        this.retryAfterSeconds = 1;
    }

    /**
     * Constructs a standardized {@code RateLimitExceededException} specifying
     * the exact wait duration before the client's token bucket will refill.
     *
     * @param retryAfterSeconds number of seconds before requests are accepted again
     */
    public RateLimitExceededException(long retryAfterSeconds) {
        super(
                String.format(
                        "Rate limit exceeded. Too many requests. Please wait %d second(s) before retrying.",
                        retryAfterSeconds),
                HttpStatus.TOO_MANY_REQUESTS);
        this.retryAfterSeconds = retryAfterSeconds;
    }
}