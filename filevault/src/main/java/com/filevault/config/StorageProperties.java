package com.filevault.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Type-safe configuration properties for custom File Vault application
 * settings.
 *
 * <p>
 * Binds the {@code filevault.*} hierarchy defined in {@code application.yaml}
 * into strongly typed Java objects, eliminating magic strings and enabling
 * compile-time
 * safety for storage paths, user quotas, rate limiting parameters, and JWT
 * secrets.
 */
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "filevault")
public class StorageProperties {

    /** Physical disk storage directory configuration. */
    private Storage storage = new Storage();

    /** Storage quota limits and allocations. */
    private Quota quota = new Quota();

    /** Token bucket rate limiting configuration parameters. */
    private RateLimit rateLimit = new RateLimit();

    /** JSON Web Token (JWT) cryptographic signing and expiration settings. */
    private Jwt jwt = new Jwt();

    /**
     * Storage path settings for Content-Addressable Storage (CAS) file blobs.
     */
    @Getter
    @Setter
    public static class Storage {

        /**
         * Filesystem directory path where physical CAS file blobs are stored.
         * Default: {@code ./storage}.
         */
        private String uploadDir = "./storage";
    }

    /**
     * Storage quota settings for user accounts.
     */
    @Getter
    @Setter
    public static class Quota {

        /**
         * Default storage quota in bytes allocated to new users (10 MB = 10,485,760
         * bytes).
         */
        private long defaultUserQuotaBytes = 10485760L;
    }

    /**
     * Bucket4j token bucket rate limiting parameters.
     */
    @Getter
    @Setter
    public static class RateLimit {

        /**
         * Maximum burst capacity of the token bucket.
         * Default: 2 tokens.
         */
        private int capacity = 2;

        /**
         * Number of tokens refilled during each refill cycle.
         * Default: 2 tokens.
         */
        private int refillTokens = 2;

        /**
         * Refill duration period in seconds.
         * Default: 1 second (guarantees 2 requests/second limit).
         */
        private int refillDurationSeconds = 1;
    }

    /**
     * JSON Web Token (JWT) security settings.
     */
    @Getter
    @Setter
    public static class Jwt {

        /**
         * 256-bit cryptographically secure secret key used to sign and verify HMAC
         * tokens.
         */
        private String secret;

        /**
         * JWT token expiration validity period in milliseconds.
         * Default: 86,400,000 ms (24 hours).
         */
        private long expirationMs = 86400000L;
    }
}