# C09: Redis Distributed Caching (`@Cacheable`) & Distributed Rate Limiting

> **Course Type**: Core
> **Navigation**: [Back to Study Guide](../filevault/guide.md) | Prerequisites: [C03](./C03-bucket4j-rate-limiting.md) | Next: Back to [Study Guide](../filevault/guide.md)
> **Maps To**: B9 | [Q17–Q19 in Interview Q&A](../filevault/interview-qa.md#q17-why-move-bucket4j-from-concurrenthashmap-to-redis-lettucebasedproxymanager)

---

## Lesson Focus
Understand how Secure File Vault scales rate limiting and admin analytics horizontally using **Redis (`redis:7-alpine`)**, **Bucket4j `LettuceBasedProxyManager`** (atomic Lua scripts + TTL eviction), and **Spring Cache (`@EnableCaching`, `@Cacheable(sync = true)`, `@CacheEvict`, `RedisCacheManager`)**.

---

## Call Chain & Responsibilities

```text
1. Distributed Rate Limiting (Every HTTP Request):
   RateLimitFilter -> RateLimitService.tryConsume("user:alice")
     └── ProxyManager<String> (Bucket4jLettuce.casBasedBuilder)
           └── Executes atomic Lua script in Redis (`filevault_redis:6379`)
                 ├── Consumes token & refreshes 30m ExpirationAfterWrite TTL
                 └── Returns ConsumptionProbe -> 200 pass or 429 + Retry-After

2. Distributed Cache-Aside (Admin Stats):
   GET /api/v1/admin/stats -> AdminService.getSystemStorageStats()
     └── @Cacheable(value = "systemStats", sync = true)
           ├── HIT  (< 1 ms) -> RedisCacheManager deserializes JSON via @Jacksonized
           └── MISS          -> Runs 4 PostgreSQL queries, stores JSON in Redis (60s TTL)

   POST /upload or DELETE /files/{id} -> @CacheEvict(value = "systemStats", allEntries = true)
     └── Immediately deletes "systemStats::SimpleKey []" from Redis
```

---

## Source Code Walkthrough

1. **Infrastructure & Dependencies** — `docker-compose.yml` (`filevault_redis`), `filevault/pom.xml` (`spring-boot-starter-data-redis` + `bucket4j_jdk17-lettuce:8.23.0`), `application.yaml` (`spring.data.redis.host/port/timeout`).
2. **Redis Cache & Bucket4j Wiring** — `filevault/src/main/java/com/filevault/config/RedisConfig.java`:
   - `@EnableCaching` activates Spring Cache AOP proxies.
   - `RedisCacheConfiguration` (`L35–L42`): Sets `entryTtl(Duration.ofSeconds(60))`, `disableCachingNullValues()`, and `RedisSerializer.json()`.
   - Explicit `CacheManager` (`RedisCacheManager`, `L50–L56`): Required in Spring Boot 4 because `spring-boot-starter-data-redis` does not auto-register `CacheManager` without `spring-boot-starter-cache` (`ERR-009`).
   - `RedisClient` (`shutdown`), `StatefulRedisConnection<String, byte[]>` (`StringCodec.UTF8` + `ByteArrayCodec.INSTANCE`), and `ProxyManager<String>` via `Bucket4jLettuce.casBasedBuilder(connection)` with `ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofMinutes(30))`.
3. **Distributed RateLimitService** — `filevault/src/main/java/com/filevault/ratelimit/RateLimitService.java`:
   - Replaces `ConcurrentHashMap<String, Bucket>` with `ProxyManager<String>`.
   - `RateLimitFilter` needs zero changes because `proxyManager.builder().build(key, this::createBucketConfiguration)` returns a standard `Bucket`.
4. **JSON Deserialization & Cache Eviction** — `StorageStatsResponse.java` (`@Jacksonized`), `AdminService.java` (`@Cacheable(value = "systemStats", sync = true)` & `@CacheEvict`), `FileService.java` (`@CacheEvict` on `uploadFile` and `deleteFile`).

---

## Mechanisms, Trade-Offs & Boundaries

- **Why BOTH `@CacheEvict` AND a `60s` TTL?**: `@CacheEvict` gives real-time accuracy when uploads/deletes go through our API; the `60s` TTL acts as a self-healing safety net if rows are ever modified outside `FileService`.
- **Cache Stampede, Penetration & Avalanche**:
  - `sync = true` prevents **Cache Stampede** (100 concurrent misses $\rightarrow$ only 1 thread queries PostgreSQL).
  - **Cache Penetration** (repeated misses for non-existent IDs) can be mitigated with Bloom filters or short-TTL negative caching.
  - **Cache Avalanche** (mass simultaneous expiry) is mitigated by adding TTL jitter across cache keys.
- **Fail-open vs Fail-closed boundary**: Today, if Redis is completely down, `RateLimitService` throws a Redis connection exception rather than failing open to an in-memory fallback.

---

## What You Must Understand
- Why `ConcurrentHashMap` fails under multi-instance horizontal scaling and leaks IP keys without TTLs.
- Why `Lettuce` (Netty non-blocking, thread-safe single connection) beats `Jedis` (blocking, connection-pool per thread).
- Why `@Jacksonized` is required when deserializing immutable `@Builder` DTOs from Redis JSON.

## What You Must Remember
- **Redis Cache Key**: `systemStats::SimpleKey []` (`TTL = 60s`).
- **Bucket4j 8.23.0**: Uses `Bucket4jLettuce.casBasedBuilder(connection)` + `.expirationAfterWrite(...)`.
- **Interview Q&A**: Review [Q17–Q19](../filevault/interview-qa.md#q17-why-move-bucket4j-from-concurrenthashmap-to-redis-lettucebasedproxymanager).
