package com.filevault.ratelimit;

import com.filevault.config.StorageProperties;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.proxy.ProxyManager;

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
     * Distributed Bucket4j proxy manager storing token buckets in Redis via
     * Lettuce.
     */
    private final ProxyManager<String> proxyManager;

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
     * Resolves a distributed {@link Bucket} stored in Redis for the specified
     * client key.
     *
     * @param key the client identifier (e.g. {@code "user:alice"} or
     *            {@code "ip:127.0.0.1"})
     * @return the Redis-backed {@link Bucket} for this client
     */
    public Bucket resolveBucket(String key) {
        return proxyManager.builder().build(key, this::createBucketConfiguration);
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
     * Builds the {@link BucketConfiguration} from
     * {@link StorageProperties.RateLimit}.
     * Passed lazily as a supplier so it is only evaluated when initializing a
     * bucket.
     */
    private BucketConfiguration createBucketConfiguration() {
        StorageProperties.RateLimit config = storageProperties.getRateLimit();
        Bandwidth limit = Bandwidth.builder()
                .capacity(config.getCapacity())
                .refillGreedy(config.getRefillTokens(), Duration.ofSeconds(config.getRefillDurationSeconds()))
                .build();

        return BucketConfiguration.builder()
                .addLimit(limit)
                .build();
    }
}