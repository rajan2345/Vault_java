# 📐 Design & Trade-Offs (Part 1): Feature Deep-Dives

> 📌 **Purpose**: Permanent, beginner-friendly **Phase A System Design, Trade-Offs & Under-the-Hood Internals** reference for features built from [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md).

---

## Feature #1: View-Only Multi-Media Content Previewer (`IDEA #1`)

### 1. The Problem & Real-World Analogy
Right now in [ShareService.java](file:///home/rzn/Projects/filevault_java/filevault/src/main/java/com/filevault/modules/share/service/ShareService.java), `SharePermission` has two levels:
- **`READ`**: Lets Bob see the file name and size in `GET /api/v1/shares/shared-with-me`, **but** calling `/download` throws `403 Forbidden`.
- **`DOWNLOAD`**: Lets Bob download the raw file onto his hard drive (`Content-Disposition: attachment`).

**Real-World Analogy (Museum Glass Case vs. Gift Shop)**:
- `READ` today is like only reading the museum catalog—you can't even look at the painting!
- `DOWNLOAD` is like buying the painting and taking it home.
- **What we are building**: The **Museum Glass Case**—Bob can look at text, images, GIFs, PDFs, audio, and video right inside the browser tab/viewer, without a "Save As" download prompt!

---

### 2. API & Security Contract

- **New Endpoint**: `GET /api/v1/shares/{fileId}/preview`
- **Authorization Rules**:
  - Allowed: **Owner**, **`FileVisibility.PUBLIC`**, **`SharePermission.READ`**, or **`SharePermission.DOWNLOAD`**.
  - Denied (`403 Forbidden`): Anyone without a share grant on a non-public file (prevents IDOR attacks).
  - Counter rule: **Does NOT increment `downloadCount`** (previewing is not downloading).
- **MIME-Type Behavior (using Apache Tika's verified `actualMimeType`)**:
  1. **Dangerous / Active Content $\rightarrow$ `403 Forbidden`**:
     - `text/html`, `application/xhtml+xml`, `image/svg+xml`, `application/javascript`, `application/x-msdownload`, `application/x-sh`, etc.
  2. **Images, GIFs, PDFs, Text/JSON (`image/*` except SVG, `application/pdf`, `text/*`, `application/json`) $\rightarrow$ `200 OK` Inline Stream**:
     - `Content-Disposition: inline; filename="..."`
  3. **Audio & Video (`audio/*`, `video/*`) $\rightarrow$ `206 Partial Content` (`Range` Streaming)**:
     - If the browser sends `Range: bytes=0-1048575`, return **`206 Partial Content`** with a **`ResourceRegion`** chunk + `Accept-Ranges: bytes` + `Content-Range`.
     - If no `Range` header is sent, return the first chunk (or stream) with `Accept-Ranges: bytes` so `<video>`/`<audio>` players know seeking is supported!
- **Built-In Google Drive-Style Viewer (`src/main/resources/static/viewer.html`)**:
  - Publicly served static page (`SecurityConfig` permits `/viewer.html`).
  - Fetches `/api/v1/shares/{fileId}/preview` with `Authorization: Bearer <jwt>`, converts the response into an in-memory `Blob` URL (`URL.createObjectURL(blob)`), and renders `<img>`, `<video controlsList="nodownload">`, `<audio controlsList="nodownload">`, `<iframe>` (PDF), or `<pre>` (Text/JSON).

---

### 3. Design & Tech-Stack Trade-Offs ("Why This Over That?")

| Decision | Chosen Approach | Rejected Alternative | Why (SDE-1 Interview Answer) |
| :--- | :--- | :--- | :--- |
| **How to tell browser "view, don't save"** | `ContentDisposition.inline()` | `ContentDisposition.attachment()` or Base64 JSON | `attachment` forces a Save-As dialog. Base64 inside JSON inflates size by **+33%** and forces full RAM buffering. `inline` streams raw binary bytes natively. |
| **How to stream video/audio** | Spring **`ResourceRegion`** + `HttpRange` (`206 Partial Content`) | Returning `byte[]` or full `200 OK` every time | `byte[]` loads an entire 50 MB video into JVM heap per user (`OutOfMemoryError`). Without `206`, `<video>` cannot jump to 0:45 without downloading the whole file first. |
| **How `viewer.html` sends JWT** | `fetch()` with `Authorization: Bearer` $\rightarrow$ `URL.createObjectURL(blob)` | Putting JWT in URL query string (`?token=...`) | URL query tokens leak into browser history, server access logs, and `Referer` headers. Sending JWT in `Authorization` via `fetch()` keeps tokens out of URLs. |
| **How to handle SVG & HTML** | **Block** `image/svg+xml` and `text/html` on inline preview | Allow all `image/*` and `text/*` blindly | SVG is XML that can contain `<script>` tags; serving it `inline` on your own origin (`localhost:8080`) executes attacker JS (**Stored XSS**)! |

---

### 4. Under-the-Hood Internals (How Spring Boot & Browsers Process This)

1. **What `ResourceRegionHttpMessageConverter` Does Inside Spring MVC**:
   ```text
   Browser sends:  GET /api/v1/shares/{id}/preview
                   Range: bytes=0-1048575
         │
         ▼
   ShareController parses HttpHeaders.getRange() -> HttpRange
         │
         ▼
   Creates ResourceRegion(resource, start=0, count=1MB)
         │
         ▼
   Spring's ResourceRegionHttpMessageConverter writes:
     HTTP/1.1 206 Partial Content
     Accept-Ranges: bytes
     Content-Range: bytes 0-1048575/5242880
     Content-Length: 1048576
     (streams ONLY that 1 MB slice from disk!)
   ```
2. **Security Headers Explained**:
   - `X-Content-Type-Options: nosniff`: Stops Chrome from ignoring `Content-Type: text/plain` and executing a disguised file as HTML/JS.
   - `Cache-Control: no-store`: Prevents confidential previews from being saved in the browser's local disk cache after closing the tab.
3. **Honest Security Reality Check**:
   - "No-Download" on the web is a **UX & policy control** (it stops casual Save-As downloads and disables download buttons), **not unbreakable DRM**—a user can always screenshot or inspect DevTools. Ultra-sensitive enterprise docs use server-side page rasterization + dynamic watermarks (`IDEA #23`).

---

## Feature #2: Expiring Share Links + Live `@EnableAsync` Audit Trail (`IDEA #12`)

### 1. The Problem & Real-World Analogy
Today, two real gaps exist in the codebase:
1. **Forever Shares**: Once Alice shares a file with Bob, Bob keeps access *forever* until Alice remembers to manually revoke it.
2. **Dormant Async Audit Trail**: `AuditService.logEvent(...)` is annotated `@Async`, **but** `FilevaultApplication` lacks `@EnableAsync` and `AuditService` is not yet injected into `ShareService` or `FileService`!

**Real-World Analogy (Visitor Badge With Expiration Date + Security Sign-In Book)**:
- Adding `expires_at` gives every share grant a **visitor badge expiration timestamp**—at `expires_at`, the door automatically stops opening (`410 Gone`) even if Alice forgets to ask for the badge back.
- Adding `@EnableAsync` + calling `AuditService.logEvent(...)` switches on the **lobby CCTV/sign-in desk** so every upload, share, preview, download, and delete is recorded on a **background worker thread** without slowing down the user's API response!

### 2. Database & API Design
- **New Flyway Migration**: `V2__add_share_expiry.sql` (never edit `V1__initial_schema.sql` once applied!):
  - `ALTER TABLE file_shares ADD COLUMN expires_at TIMESTAMP WITH TIME ZONE NULL;`
  - `CREATE INDEX idx_file_shares_expires_at ON file_shares(expires_at) WHERE expires_at IS NOT NULL;` *(partial index — keeps index tiny!)*
- **DTO & Entity**:
  - `FileShare.expiresAt` (`Instant`) + `isExpired()` helper (`expiresAt != null && Instant.now().isAfter(expiresAt)`).
  - `ShareRequest.expiresAt` (optional `@Future`).
  - `ShareSummary` exposes `expiresAt`.
- **Enforcement**:
  - Both `ShareService.downloadSharedFile` and `ShareService.previewSharedFile` reject expired shares with **HTTP `410 Gone`**.
  - `ShareService.listSharedWithMe` filters out expired shares cleanly so recipients don't see dead links.
- **Audit Wiring & Admin Endpoint**:
  - `FilevaultApplication`: add `@EnableAsync`.
  - `ShareService`: log `FILE_SHARE`, `FILE_SHARE_REVOKE`, `FILE_PREVIEW`, `FILE_DOWNLOAD`.
  - `FileService`: log `FILE_UPLOAD`, `FILE_DELETE`.
  - `AdminController`: add `GET /api/v1/admin/audit-logs` (paginated, newest first).

### 3. Design & Tech-Stack Trade-Offs ("Why This Over That?")
| Decision | Chosen Approach | Rejected Alternative | Why (SDE-1 Interview Answer) |
| :--- | :--- | :--- | :--- |
| **Schema Change** | New **`V2__add_share_expiry.sql`** | Editing `V1__initial_schema.sql` | Flyway checksums `V1` in `flyway_schema_history`; editing an already-applied migration crashes app startup and breaks production rollouts! |
| **Expiry Check Strategy** | **Lazy read-time check** (`expiresAt != null && now.isAfter(expiresAt)`) + **partial index** | Relying *only* on a cron job every hour | Cron jobs leave an expiration gap (a share expired at 10:01 stays accessible until 11:00!). Checking at read time guarantees **exact-second enforcement**. |
| **HTTP Status for Expired Share** | **`410 Gone`** | `404 Not Found` or `500` | Per RFC 9110, `410 Gone` tells clients *"this access grant existed previously and has expired"*—clearer for frontends & debugging. |
| **Audit Threading** | Spring **`@EnableAsync` + `@Async`** | Synchronous DB `INSERT` inside request | Audit logging is non-critical side-effect I/O; offloading it to a background thread pool keeps user API latency low and isolates audit DB failures. |

### 4. Under-the-Hood Internals
1. **Why `@Async` Does NOTHING Without `@EnableAsync`**:
   - `@Async` relies on **Spring AOP Proxies**. When `@EnableAsync` is present, Spring wraps `AuditService` in a dynamic proxy that intercepts `logEvent(...)` and submits it as a `Runnable` to a `TaskExecutor` thread pool (`SimpleAsyncTaskExecutor` / `ThreadPoolTaskExecutor`). Without `@EnableAsync`, the proxy is never created and `logEvent(...)` executes **synchronously** on the Tomcat HTTP thread!
2. **Classic Spring Self-Invocation Trap (`this.logEvent(...)`)**:
   - Notice in `AuditService.java` line 80–82, the 3-arg overload calls `logEvent(userId, action, null, details, null)` directly (`this.logEvent(...)`). Because both are annotated `@Async`, callers from *outside* `AuditService` (`ShareService`, `FileService`) hit the proxy properly and run asynchronously!
3. **Why Partial Index (`WHERE expires_at IS NOT NULL`)**:
   - In PostgreSQL, if 80% of shares never expire (`NULL`), a partial index only indexes the 20% of rows that *do* have an expiration timestamp—saving disk space and making future expiry-cleanup jobs lightning fast!

---

## Feature #3: CAS Upload Concurrency Race Protection & `Idempotency-Key` (`IDEA #28`)

### 1. The 3 Real Problems We Are Solving

Right now, `FileService.uploadFile(...)` works fine for **one user uploading at a time**, **but** breaks under two real-world conditions:

1. **Problem A — Concurrent New-Hash Crash**:
   Suppose Alice and Bob upload the exact same brand-new `invoice.pdf` at the exact same millisecond:
   - Thread A checks `findBySha256Hash` $\rightarrow$ empty!
   - Thread B checks `findBySha256Hash` $\rightarrow$ empty!
   - Thread A inserts into `file_contents` $\rightarrow$ succeeds.
   - Thread B tries to insert the same `sha256_hash` $\rightarrow$ **crashes** with `DataIntegrityViolationException`!

2. **Problem B — Lost Update on `reference_count`**:
   Suppose `invoice.pdf` already has `reference_count = 1`. Two users upload it at the same millisecond:
   - Both threads read `referenceCount = 1` into Java.
   - Both add `1 + 1 = 2` in Java memory.
   - Both save `2` to PostgreSQL $\rightarrow$ **one increment is lost!** (`2` instead of `3`).

3. **Problem C — Flaky Network Retry**:
   A user taps "Upload" on mobile Wi-Fi. Our server saves the file, **but** the Wi-Fi drops before the phone receives `201 Created`. The phone retries the exact same request $\rightarrow$ creating a duplicate upload or `409 Conflict`.

---

### 2. Tech #1: PostgreSQL Atomic `UPSERT` (`INSERT ... ON CONFLICT DO UPDATE`)

#### What Is It & What Does It Implement?
Instead of Java running two separate steps (`SELECT` $\rightarrow$ `if/else` $\rightarrow$ `INSERT` or `UPDATE`), PostgreSQL's `INSERT ... ON CONFLICT DO UPDATE` (often called **`UPSERT`**) combines **"insert if new, or increment if it already exists"** into **one single atomic SQL statement**.

#### Real-World Analogy
Doing `refCount = refCount + 1` in Java is like two bank tellers reading `$100` on paper and both writing `$101`. Letting PostgreSQL do `reference_count = file_contents.reference_count + 1` is like one locked ledger where Teller B automatically waits 1 millisecond until Teller A finishes, then adds `+1` on top of the updated value.

#### How It Works Under the Hood
```text
Thread A & Thread B both send:
  INSERT INTO file_contents (..., sha256_hash, ..., reference_count)
  VALUES (..., 'a94a...', ..., 1)
  ON CONFLICT (sha256_hash)
  DO UPDATE SET reference_count = file_contents.reference_count + 1;

PostgreSQL execution:
  1. Thread A grabs the row-index lock on 'a94a...', inserts row (reference_count = 1).
  2. Thread B sees the unique index conflict, waits for Thread A, then runs DO UPDATE
     -> reference_count becomes 2!
  Result: ZERO crashes, ZERO lost updates!
```

#### Why This Over Alternatives?
- **Vs. `synchronized` in Java**: `synchronized` only locks threads inside **one single JVM**. If you scale to 2 Spring Boot servers behind a load balancer, Server 1 and Server 2 will still collide! PostgreSQL `UPSERT` works across **all** servers.
- **Vs. JPA `findBySha256Hash` + `save()`**: Separate read-then-write suffers from both `DataIntegrityViolationException` and Lost Updates under concurrency.

---

### 3. Tech #2: JPA Pessimistic Row Locking (`@Lock(LockModeType.PESSIMISTIC_WRITE)`)

#### What Is It & What Does It Implement?
`@Lock(LockModeType.PESSIMISTIC_WRITE)` is a Spring Data JPA annotation that tells Hibernate to emit **`SELECT ... FOR UPDATE`** in PostgreSQL. It locks **only that specific `file_contents` row** until the current `@Transactional` method finishes.

#### Why Do We Need It on `deleteFile(...)`?
Imagine Alice deletes `invoice.pdf` (`reference_count = 1`) at the exact same millisecond Charlie uploads `invoice.pdf`:
- Without a row lock, Alice could see `reference_count == 0` and delete the physical file from `./storage/` **at the exact moment** Charlie's upload increments it!
- With `PESSIMISTIC_WRITE`, PostgreSQL forces Alice's delete and Charlie's increment on *that same hash* to happen one after another cleanly (while uploads of *other* files run 100% in parallel!).

#### Why This Over Alternatives?
- **Vs. No Lock**: Risks deleting a physical file on disk while another user's upload just linked to it.
- **Vs. Optimistic Locking (`@Version`)**: Optimistic locking throws an exception and fails the request when a conflict happens; `PESSIMISTIC_WRITE` cleanly queues the second thread for a few microseconds so the user's request succeeds.

---

### 4. Tech #3: Database-Backed `Idempotency-Key` (`V3__add_idempotency_keys.sql`)

#### What Is It & What Does It Implement?
An **`Idempotency-Key`** is a unique client-generated ID (like a UUID) sent in the HTTP header (`Idempotency-Key: 550e8400-...`).
"Idempotent" means: **running the exact same request 1 time or 5 times produces the exact same result and charges quota only once.**

#### How It Works Under the Hood
We add a new Flyway migration `V3__add_idempotency_keys.sql` with:
- `user_id`, `idempotency_key`, `file_id`, `deduplicated`, `created_at`
- **`CONSTRAINT uq_idempotency_user_key UNIQUE (user_id, idempotency_key)`**

```text
POST /api/v1/files/upload  (Header: Idempotency-Key: abc-123)
         │
         ▼
1. Check `idempotency_keys` for (user_id, 'abc-123')
   ├── FOUND (Retry!) ──► Return the already-saved UploadResponse immediately!
   │                      (0 disk writes, 0 extra quota charged!)
   └── NOT FOUND      ──► Run normal upload + save (user_id, 'abc-123', file_id)
                          inside the SAME @Transactional block!
```

#### Why This Over Alternatives?
- **Vs. In-Memory `ConcurrentHashMap`**: Lost whenever Spring Boot restarts, and fails if a retry hits a second server instance.
- **Vs. Global `idempotency_key` without `user_id`**: Scoping by `(user_id, idempotency_key)` prevents User B from accidentally colliding with User A's key.

---

### 5. Exact Files We Will Build in Phase B (One File at a Time)
1. `V3__add_idempotency_keys.sql` — Flyway migration creating `idempotency_keys`
2. `IdempotencyKey.java` + `IdempotencyKeyRepository.java` — Entity & lookup repository
3. `FileContentRepository.java` — Atomic PostgreSQL `UPSERT` + `PESSIMISTIC_WRITE` locked finder
4. `FileService.java` + `FileController.java` — Wire `Idempotency-Key` header + atomic CAS upsert & locked delete

---

## Feature #4: Redis Distributed Caching & Rate Limiting (`IDEA #17`)

### 1. The 2 Real Problems We Are Solving

Right now, FileVault runs cleanly on **1 single server**, **but** hits two major walls as traffic grows or when we add a 2nd server behind a load balancer:

1. **Problem A — Repeated Expensive Aggregation Queries**:
   Look at `AdminService.getSystemStorageStats()`: every single refresh runs **4 full-table SQL queries** (`users`, `file_contents` SUM, `user_files` COUNT, `file_contents` COUNT). At 1,000,000 files, scanning and summing those tables on every page load hammers PostgreSQL CPU!
2. **Problem B — Single-JVM Rate-Limit Memory (`ConcurrentHashMap`)**:
   `RateLimitService` currently stores Bucket4j buckets in JVM RAM (`ConcurrentHashMap<String, Bucket>`):
   - **Broken across 2+ servers**: If Alice hits Server 1 (2 requests) and Server 2 (2 requests), she gets **double** the allowed rate limit!
   - **Memory leak over time**: Old anonymous IP keys (`"ip:..."`) stay in RAM forever because `ConcurrentHashMap` has no automatic TTL expiration!

---

### 2. Tech #1: Redis + Spring Cache (`@EnableCaching`, `@Cacheable`, `@CacheEvict`)

#### What Is Redis & What Does Spring Cache Implement?
- **Redis** is an ultra-fast **in-memory key-value data store** running in its own Docker container (`redis:7-alpine`, port `6379`). Think of PostgreSQL as your **filing cabinet on hard disk** (durable, slower for repeated aggregations), and Redis as a **whiteboard right next to the desk in RAM** (sub-millisecond reads!).
- **Spring Cache (`@EnableCaching` + `@Cacheable` + `@CacheEvict`)** implements the **Cache-Aside (Lazy Loading) Pattern** automatically using Spring AOP proxies—zero manual `redisTemplate.opsForValue().get()` boilerplate in your business services!

#### How It Works Under the Hood (Cache-Aside + Eviction)
```text
1. Admin calls GET /api/v1/admin/stats:
   @Cacheable("systemStats")
        │
        ▼
   [ Spring Cache AOP Proxy checks Redis key "systemStats::SimpleKey []" ]
     ├── CACHE HIT  (< 1 ms) ──► Deserializes JSON from Redis & returns immediately!
     │                           (ZERO SQL queries sent to PostgreSQL!)
     └── CACHE MISS          ──► Runs AdminService.getSystemStorageStats() (4 SQL queries)
                                 Saves result JSON into Redis with TTL = 60s
                                 Returns result!

2. Any user uploads or deletes a file (`FileService.uploadFile` / `deleteFile`):
   @CacheEvict(value = "systemStats", allEntries = true)
     └── Immediately deletes the stale Redis key so the next dashboard read stays accurate!
```

#### Classic Production Failure Modes (SDE-1 Interview Gold!)
1. **Cache Stampede**: A hot key expires and 500 concurrent requests all miss Redis at once and slam PostgreSQL simultaneously. *(Fix: `sync = true` on `@Cacheable` or probabilistic early refresh.)*
2. **Cache Penetration**: Attackers query non-existent IDs that never exist in DB or cache. *(Fix: Bloom filters or short-TTL negative caching.)*
3. **Cache Avalanche**: Thousands of keys expire at the exact same second. *(Fix: add random jitter to TTLs.)*

#### Why This Over Alternatives?
- **Vs. In-Memory `ConcurrentHashMap` / Caffeine**: Local JVM caches cannot be shared across 2+ Spring Boot instances (Server 1 would show stale stats after Server 2 processed an upload!).
- **Vs. No Cache**: Repeated `SUM`/`COUNT` aggregations degrade PostgreSQL under load.

---

### 3. Tech #2: Distributed Bucket4j via Redis (`LettuceBasedProxyManager`)

#### What Is It & What Does It Implement?
Instead of each JVM holding its own `ConcurrentHashMap<String, Bucket>`, Bucket4j's **`ProxyManager<String>`** stores every user/IP's token bucket inside **shared Redis** using Spring Boot's **Lettuce** Redis client.

#### How It Works Under the Hood
- When `RateLimitFilter` calls `tryConsume("user:alice")`, Bucket4j sends an **atomic Lua script** to Redis.
- Redis executes the token refill math + decrement **atomically in one single thread** (zero race conditions even across 10 Spring Boot servers!).
- Each bucket gets an automatic **Redis TTL** (ExpirationAfterWrite), so inactive anonymous IP buckets automatically vanish from RAM!

#### Why This Over Alternatives?
- **Vs. JVM `ConcurrentHashMap`**: Shared across all servers + automatic TTL eviction (zero RAM leak!).
- **Vs. PostgreSQL `rate_limits` table**: Disk-backed SQL `UPDATE`s on every HTTP request would crush database latency (`5–20 ms` vs `< 1 ms` in Redis).

---

### 4. Exact Files We Will Build in Phase B (One File at a Time)
1. `docker-compose.yml` — Add `redis:7-alpine` container (`6379`) with healthcheck
2. `filevault/pom.xml` — Add `spring-boot-starter-data-redis` + `bucket4j_jdk17-lettuce`
3. `application.yaml` — Configure `spring.data.redis.host/port`
4. `RedisConfig.java` (`@EnableCaching` + JSON `RedisCacheConfiguration` + Bucket4j `ProxyManager`)
5. `RateLimitService.java` — Upgrade from `ConcurrentHashMap` to Redis `ProxyManager`
6. `AdminService.java` + `FileService.java` — Add `@Cacheable("systemStats")` & `@CacheEvict(value = "systemStats", allEntries = true)`

---

## Feature #5: HTTP Conditional Caching (`ETag` + `304 Not Modified` + `immutable`) (`IDEA #27`)

### 1. The Problem & Real-World Analogy
Suppose Alice shares a **10 MB PDF** as `PUBLIC`, and 1,000 browsers or a CDN re-fetch `GET /api/v1/shares/public/{fileId}/download`.
- **Today**: Every request reads 10 MB off disk and streams 10 MB over the network again (`200 OK`).
- **With `ETag` + `304 Not Modified`**:
  1. On the first download, Spring Boot emits **`ETag: "<sha256_hash>"`** and **`Cache-Control: public, max-age=31536000, immutable`**.
  2. On repeat requests, the browser sends **`If-None-Match: "<sha256_hash>"`**.
  3. Spring's `ServletWebRequest.checkNotModified(sha256Hash)` compares the header against the file's SHA-256 hash and replies **`304 Not Modified`** with **0 body bytes**!

### 2. Why `ETag` (SHA-256) Over `Last-Modified`?
- **`Last-Modified`** only has **1-second** granularity and breaks when clocks drift or files are restored with new timestamps.
- **`ETag` = SHA-256 Hash** is an **exact mathematical fingerprint** of the file bytes that we already store in `file_contents`!

### 3. Why `public, max-age=31536000, immutable` ONLY on Public CAS Downloads?
- **Public downloads**: Content-addressable blobs never mutate under the same `FileContent` hash, so CDNs/browsers can cache them for 1 year safely.
- **Private `/preview` endpoint**: Keeps `Cache-Control: no-store` so sensitive documents are never persisted in browser disk cache!
