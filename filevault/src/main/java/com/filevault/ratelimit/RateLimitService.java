package com.filevault.ratelimit;

import com.filevault.config.StorageProperties;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service managing client request rate limiting using the Token Bucket
 * algorithm (Bucket4j).
 *
 * <p>
 * Maintains an in-memory, thread-safe cache of {@link Bucket} instances keyed
 * by client identity
 * (authenticated username or remote IP address). Enforces the rate limits
 * configured in
 * {@link StorageProperties.RateLimit} (default: 2 requests/second burst
 * capacity).
 *
 * <p>
 * Provides atomic, non-blocking token consumption via
 * {@link #tryConsume(String)}, returning
 * a {@link ConsumptionProbe} that indicates whether the request is permitted
 * and how many nanoseconds
 * the client must wait if rejected.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RateLimitService {

    /**
     * Type-safe application configuration properties supplying rate limit
     * thresholds.
     */
    private final StorageProperties storageProperties;

    /**
     * Thread-safe in-memory cache mapping client identity keys to their active
     * token buckets.
     */
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /**
     * Attempts to consume a single token from the bucket associated with the
     * specified client key.
     *
     * <p>
     * If the bucket does not exist yet, it is atomically created with full initial
     * capacity.
     *
     * @param key the client identifier (e.g. {@code "user:alice"} or
     *            {@code "ip:192.168.1.1"})
     * @return a {@link ConsumptionProbe} containing the consumption outcome and
     *         wait-time diagnostics
     */
    public ConsumptionProbe tryConsume(String key) {
        Bucket bucket = resolveBucket(key);
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

        if (probe.isConsumed()) {
            log.trace("Rate limit check passed for key [{}]. Remaining tokens: {}", key, probe.getRemainingTokens());
        } else {
            log.warn("Rate limit exceeded for key [{}]. Nanos to wait: {}", key, probe.getNanosToWaitForRefill());
        }

        return probe;
    }

    /**
     * Resolves the {@link Bucket} for the specified key, creating a new bucket if
     * one does not exist.
     *
     * @param key the client identifier
     * @return the active {@link Bucket} for this client
     */
    public Bucket resolveBucket(String key) {
        return buckets.computeIfAbsent(key, this::createBucket);
    }

    /**
     * Retrieves the current number of available tokens in the bucket for the
     * specified key.
     *
     * @param key the client identifier
     * @return available tokens count
     */
    public long getAvailableTokens(String key) {
        return resolveBucket(key).getAvailableTokens();
    }

    /**
     * Creates a new {@link Bucket} configured according to
     * {@link StorageProperties.RateLimit}.
     *
     * <p>
     * Uses greedy refill strategy to smoothly replenish tokens across the
     * configured duration window.
     *
     * @param key the client identifier (used for logging)
     * @return a newly initialized {@link Bucket}
     */
    private Bucket createBucket(String key) {
        StorageProperties.RateLimit config = storageProperties.getRateLimit();

        log.debug("Initializing new Bucket4j token bucket for key [{}] with capacity [{}] and refill rate [{}/{}s]",
                key, config.getCapacity(), config.getRefillTokens(), config.getRefillDurationSeconds());

        Bandwidth limit = Bandwidth.builder()
                .capacity(config.getCapacity())
                .refillGreedy(config.getRefillTokens(), Duration.ofSeconds(config.getRefillDurationSeconds()))
                .build();

        return Bucket.builder()
                .addLimit(limit)
                .build();
    }
}