package com.filevault.config;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.time.Duration;

/**
 * Central Redis configuration for distributed metadata caching
 * ({@code @Cacheable})
 * and distributed Bucket4j rate limiting across application instances.
 */
@Configuration
@EnableCaching
public class RedisConfig {

    /**
     * Configures Spring Cache to store entries in Redis as JSON with a 60-second
     * TTL,
     * skipping {@code null} results so empty values are not accidentally cached.
     *
     * @return configured {@link RedisCacheConfiguration}
     */
    @Bean
    public RedisCacheConfiguration cacheConfiguration() {
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofSeconds(60))
                .disableCachingNullValues()
                .serializeValuesWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(RedisSerializer.json()));
    }

    /**
     * Registers the {@link RedisCacheManager} bean required by
     * {@code @EnableCaching},
     * wired with Spring Boot's {@link RedisConnectionFactory} and our 60s JSON
     * config.
     */
    @Bean
    public CacheManager cacheManager(
            RedisConnectionFactory connectionFactory,
            RedisCacheConfiguration cacheConfiguration) {
        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(cacheConfiguration)
                .build();
    }

    /**
     * Creates the Lettuce {@link RedisClient} managed by Spring.
     * {@code destroyMethod = "shutdown"} ensures clean Netty thread-pool shutdown
     * on exit.
     */
    @Bean(destroyMethod = "shutdown")
    public RedisClient redisClient(
            @Value("${spring.data.redis.host:localhost}") String host,
            @Value("${spring.data.redis.port:6379}") int port) {
        return RedisClient.create(RedisURI.builder()
                .withHost(host)
                .withPort(port)
                .build());
    }

    /**
     * Opens a thread-safe Lettuce connection mapping UTF-8 string keys (e.g.
     * {@code "user:alice"})
     * to compact {@code byte[]} Bucket4j token states.
     */
    @Bean(destroyMethod = "close")
    public StatefulRedisConnection<String, byte[]> bucket4jRedisConnection(RedisClient redisClient) {
        return redisClient.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
    }

    /**
     * Builds Bucket4j's distributed {@link ProxyManager} backed by Redis atomic Lua
     * scripts,
     * automatically expiring inactive buckets after their refill window.
     */
    @Bean
    public ProxyManager<String> bucket4jProxyManager(StatefulRedisConnection<String, byte[]> connection) {
        return Bucket4jLettuce.casBasedBuilder(connection)
                .expirationAfterWrite(
                        ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofMinutes(30)))
                .build();
    }
}