# Target Resume & Interview Q&A: Secure File Vault

> Below are **target SDE-1 resume bullets** and **first-person spoken interview answers** grounded strictly in the implemented backend codebase (`filevault/`). Review and master the underlying [Backend Study Guide](./guide.md) before using them in live interviews.
> **Analysis Scope**: Backend REST API (`Java 27`, `Spring Boot 4.1.2`, `PostgreSQL 16`, `Flyway`, `Spring Security`, `Bucket4j`, `Apache Tika`).

---

## Project Summary (Resume-Ready)

Built a multi-user **Secure File Vault** REST API supporting deduplicated file storage, hierarchical folders, dynamic multi-criteria search, granular user-to-user sharing, and admin storage analytics. Designed for stateless horizontal auth, magic-byte upload inspection, and zero-duplicate physical persistence.

### Tech Stack
Java 27 + Spring Boot + Spring Security (JWT) + PostgreSQL + Flyway + Apache Tika + Bucket4j

---

## Resume Bullets (SDE-1 Target)

- **Content-Addressable Storage (CAS) Deduplication & Safe Deletion:** Separated logical file metadata (`user_files`) from physical blob records (`file_contents`) indexed by streaming SHA-256 digests (`HashUtils`) and sharded disk paths (`ab/cd/<hash>`), eliminating duplicate disk writes on identical uploads across users while enforcing quota accounting and reference-counted garbage collection (`ON DELETE RESTRICT` + explicit `flush()` before physical unlink when `reference_count == 0`).
- **Magic-Byte Upload Verification:** Integrated an `Apache Tika` singleton (`MimeTypeDetector`) using `8 KB` `BufferedInputStream` `mark`/`reset` stream rewinding to inspect binary file headers before hashing and persistence, capturing true `actual_mime_type` alongside client-declared headers without buffering entire files in memory.
- **Per-Identity Token-Bucket Rate Limiting:** Implemented a `Bucket4j` `OncePerRequestFilter` (`RateLimitFilter`) placed after `JwtAuthenticationFilter` in the Spring Security chain to throttle requests per authenticated username (`user:<name>`) or proxy-aware client IP (`X-Forwarded-For`), short-circuiting bursts with HTTP `429 Too Many Requests`, `Retry-After` headers, and RFC 7807 JSON error bodies while bypassing `/swagger-ui` and `/actuator` static assets.
- **Stateless JWT Security & Granular Sharing:** Built stateless HMAC-signed JWT authentication (`SessionCreationPolicy.STATELESS`), `BCrypt` password hashing, `ROLE_ADMIN` endpoint isolation, and `ShareService` access gates distinguishing owner, `PUBLIC`, `READ`, and `DOWNLOAD` permissions with atomic download-counter tracking.
- **Dynamic Search & Compliance Schema:** Modeled versioned `PostgreSQL` migrations via `Flyway` (`V1__initial_schema.sql`), dynamic multi-filter search via JPA `Specification` (`UserFileSpecification`), and a non-repudiation `audit_logs` data layer (`AuditService`, `AuditLogRepository`) for paginated user/file activity queries.
- **View-Only Multi-Media Content Previewer:** Built an inline preview pipeline (`GET /api/v1/shares/{fileId}/preview`) supporting images, GIFs, PDFs, audio, video, and text for owners, `PUBLIC` files, and `READ`/`DOWNLOAD` shares using `@Transactional(readOnly = true)`, `Content-Disposition: inline`, `ResourceRegion` HTTP `206 Partial Content` (`1 MB` chunks), XSS MIME blocking (`image/svg+xml`, `text/html`), `nosniff`/`no-store` headers, and a zero-build `fetch()` + `Blob` URL viewer (`viewer.html`).
- **Expiring Share Links & Live Async Audit Trail:** Evolved `file_shares` via `Flyway` `V2__add_share_expiry.sql` (`TIMESTAMP WITH TIME ZONE` + partial index), enforcing `@Future` input validation, lazy read-time expiration (`410 Gone`), and non-blocking `audit_logs` persistence across uploads, shares, previews, downloads, and deletions using `@EnableAsync` + `GET /api/v1/admin/audit-logs`.
- **Race-Free CAS Uploads & Idempotent Retries:** Eliminated simultaneous-upload `DataIntegrityViolationException` races and Java lost updates by replacing read-modify-write logic with PostgreSQL `INSERT ... ON CONFLICT (sha256_hash) DO UPDATE RETURNING reference_count`, serializing deletions with `@Lock(PESSIMISTIC_WRITE)` (`SELECT ... FOR UPDATE`), and persisting per-user `Idempotency-Key` records (`V3__add_idempotency_keys.sql`).
- **Redis Distributed Caching & Rate Limiting:** Migrated `Bucket4j` from single-JVM `ConcurrentHashMap` to shared `Redis` via `LettuceBasedProxyManager` with TTL eviction, and added JSON Cache-Aside caching (`@Cacheable(sync = true)` + `60s` TTL + `@CacheEvict`) with an explicit `RedisCacheManager` and `@Jacksonized` DTO deserialization.

---

## Resume $\rightarrow$ Interview Expansion Map

| Pillar ID | Bullet Title | Resume Trigger Keywords | Main Interviewer Question | Q# | Core Lesson |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **B1** | CAS Deduplication & Safe Deletion | `user_files`, `file_contents`, `SHA-256`, `reference_count` | Why split metadata and physical blobs, and how do you delete safely? | **Q1, Q2** | [C01](../guide-backend/C01-cas-deduplication.md) |
| **B2** | Magic-Byte Upload Verification | `Apache Tika`, `mark/reset`, `actual_mime_type` | How do you inspect magic bytes without consuming the upload stream? | **Q3** | [C02](../guide-backend/C02-tika-mime-validation.md) |
| **B3** | Token-Bucket Rate Limiting | `Bucket4j`, `RateLimitFilter`, `429`, `Retry-After` | Why put `RateLimitFilter` after `JwtAuthenticationFilter`? | **Q4** | [C03](../guide-backend/C03-bucket4j-rate-limiting.md) |
| **B4** | Stateless JWT & Granular Sharing | `SessionCreationPolicy.STATELESS`, `READ` vs `DOWNLOAD` | How do stateless JWT auth and share permissions enforce access? | **Q5, Q6** | [C04](../guide-backend/C04-stateless-jwt-rbac.md) |
| **B5** | Dynamic Search & Audit Schema | `Flyway`, `Specification`, `audit_logs` | How does dynamic filtering work without SQL injection, and how is audit logging structured? | **Q7** | [C05](../guide-backend/C05-async-audit-and-search.md) |
| **B6** | View-Only Multi-Media Previewer | `ResourceRegion`, `206 Partial Content`, `inline`, `nosniff`, `viewer.html` | Why `ResourceRegion` over `byte[]`, why block SVG/HTML, and why `fetch()` + `Blob` URL? | **Q8–Q11** | [C06](../guide-backend/C06-inline-media-previewer.md) |
| **B7** | Expiring Shares & Async Audit | `V2`, partial index, `410 Gone`, `@EnableAsync` | Why `V2` + partial index, why `410 Gone`, and why `@EnableAsync` matters for `readOnly`? | **Q12–Q13** | [C07](../guide-backend/C07-expiring-shares-and-async-audit.md) |
| **B8** | CAS Concurrency & Idempotency | `ON CONFLICT DO UPDATE`, `PESSIMISTIC_WRITE`, `Idempotency-Key` | Why PostgreSQL `UPSERT` over `synchronized`, why `FOR UPDATE`, and why `Idempotency-Key`? | **Q14–Q16** | [C08](../guide-backend/C08-cas-concurrency-and-idempotency.md) |
| **B9** | Redis Caching & Rate Limiting | `LettuceBasedProxyManager`, `@Cacheable(sync=true)`, `@CacheEvict`, `RedisCacheManager` | Why Redis over `ConcurrentHashMap`, how do you prevent Cache Stampede/Penetration/Avalanche, and why `@Jacksonized`? | **Q17–Q19** | [C09](../guide-backend/C09-redis-caching-and-rate-limiting.md) |

---

## Interview Questions & Spoken Answers

### Q1 Why separate `user_files` and `file_contents` in CAS?
- **Pillar**: B1
- **Trigger**: *"Separated logical file metadata (`user_files`) from physical blob records (`file_contents`)"*
- **Evaluates**: Data modeling, deduplication mechanics, and schema constraints
- **Study Link**: [C01 CAS Deduplication](../guide-backend/C01-cas-deduplication.md)

**Interviewer Question**: Why didn't you just store a `file_path` column directly on a single `files` table? How does your two-table design handle two users uploading the exact same PDF with different names?

**Spoken Answer**:
If we stored `file_path` directly on one table, two users uploading the same 10 MB PDF would either write 20 MB to disk or share one row and break when one user renames or deletes their copy. Splitting into `file_contents` (physical layer) and `user_files` (logical layer) solves both. `file_contents` is keyed by a unique indexed `sha256_hash` and tracks `storage_path` and `reference_count`. When Alice uploads `tax.pdf`, we write the blob once under a 2-level sharded path (`ab/cd/<sha256>`), insert `file_contents` with `reference_count = 1`, and create Alice's `user_files` row pointing to it. When Bob uploads the exact same bytes as `bob_copy.pdf`, `findBySha256Hash` hits, so we skip disk I/O completely, increment `reference_count` to `2`, and insert a separate `user_files` row for Bob—keeping his filename, folder, visibility, and quota independent.

**Follow-up 1**: How do you prevent deleting Bob's file when Alice deletes hers?
**Trigger**: *"reference-counted garbage collection"*
**Spoken Answer**:
In `FileService.deleteFile`, we first delete Alice's logical `user_files` row and call `userFileRepository.flush()` immediately, because `user_files.content_id` has an `ON DELETE RESTRICT` foreign key to `file_contents`. After refunding Alice's `used_storage_bytes`, we decrement `reference_count`. Only when `reference_count == 0` do we delete the `file_contents` row and unlink the physical blob in `LocalStorageServiceImpl.delete`; when it drops from `2` to `1`, Bob's physical file stays untouched.

**Follow-up 2**: What happens if Alice and Bob upload the exact same brand-new file at the exact same millisecond?
**Trigger**: *"eliminating duplicate disk writes on identical uploads"*
**Spoken Answer**:
In the current single-transaction code, both threads could see `findBySha256Hash` return empty and race to `INSERT` into `file_contents`. The unique index `idx_file_contents_hash` on `sha256_hash` prevents two rows from being committed, so the second transaction fails with a `DataIntegrityViolationException`. If we scale this for high concurrency, the clean fix is catching that unique-constraint conflict and retrying the `findBySha256Hash` lookup (or using PostgreSQL `INSERT ... ON CONFLICT DO UPDATE` / pessimistic locking) so the second upload turns into a clean deduplication hit.

---

### Q2 Why shard disk paths like `ab/cd/<sha256>` and why charge quota on deduplicated hits?
- **Pillar**: B1
- **Trigger**: *"sharded disk paths (`ab/cd/<hash>`)"* and *"enforcing quota accounting"*
- **Evaluates**: Filesystem internals and multi-tenant product logic
- **Study Link**: [C01 CAS Deduplication](../guide-backend/C01-cas-deduplication.md)

**Interviewer Question**: Why create `ab/cd/` subdirectories instead of putting all files in `./storage/`, and shouldn't a deduplicated upload be free against the user's quota?

**Spoken Answer**:
Putting millions of files inside one `./storage/` directory degrades Linux filesystem directory-lookup performance and can hit inode/entry limits. Taking the first 4 hex characters of the SHA-256 hash (`ab/cd/<hash>`) distributes blobs evenly across $256 \times 256 = 65,536$ buckets. As for quota, we intentionally charge `users.used_storage_bytes` based on **logical** file size even on a CAS hit. Otherwise, an attacker could probe whether another user already uploaded a sensitive file by watching whether their own quota changed, and users could store unlimited logical files for free.

---

### Q3 How does Apache Tika inspect streams without breaking SHA-256 hashing?
- **Pillar**: B2
- **Trigger**: *"using `8 KB` `BufferedInputStream` `mark`/`reset` stream rewinding"*
- **Evaluates**: Java I/O streams and memory-safe upload processing
- **Study Link**: [C02 Tika MIME Validation](../guide-backend/C02-tika-mime-validation.md)

**Interviewer Question**: Reading an `InputStream` consumes it. How do you detect the magic bytes with Apache Tika and still compute the SHA-256 hash and save the file to disk?

**Spoken Answer**:
In `MimeTypeDetector.detectMimeType`, we wrap the stream in a `BufferedInputStream` if `markSupported()` is false, call `stream.mark(8192)`, let Apache Tika read only the leading magic-byte header (up to 8 KB), and call `stream.reset()` inside a `finally` block. That rewinds the stream back to byte 0 without loading a 50 MB file into a `byte[]`. Then `FileService.uploadFile` opens fresh streams from `MultipartFile` for `HashUtils.calculateSha256` and `LocalStorageServiceImpl.store`. We also initialize `new Tika()` once as a Spring `@Component` singleton so config loading only happens at startup.

**Follow-up 1**: Does your upload endpoint currently reject a file if the declared MIME type doesn't match Tika's detected MIME type?
**Trigger**: *"capturing true `actual_mime_type` alongside client-declared headers"*
**Spoken Answer**:
Right now `FileService.uploadFile` records both `declared_mime_type` and `actual_mime_type` on `UserFile`, and `MimeTypeDetector` provides `isMimeTypeConsistent` (which strips parameters like `; charset=utf-8` and normalizes aliases like `image/jpg` vs `image/jpeg`). Calling `isMimeTypeConsistent` directly inside `uploadFile` to reject mismatches—or blocking dangerous active types like `text/html` and `image/svg+xml` on preview—is the exact guard we can turn on as strict policy.

---

### Q4 Why place `RateLimitFilter` after `JwtAuthenticationFilter`?
- **Pillar**: B3
- **Trigger**: *"placed after `JwtAuthenticationFilter` in the Spring Security chain"*
- **Evaluates**: Servlet filter ordering and rate-limiting architecture
- **Study Link**: [C03 Bucket4j Rate Limiting](../guide-backend/C03-bucket4j-rate-limiting.md)

**Interviewer Question**: Usually rate limiting goes as early as possible. Why did you register `RateLimitFilter` *after* `JwtAuthenticationFilter` in `SecurityConfig`?

**Spoken Answer**:
Because our `RateLimitFilter` keys authenticated users by `"user:" + auth.getName()` from `SecurityContextHolder`, and only falls back to `"ip:" + clientIp` for anonymous traffic. If `RateLimitFilter` ran *before* `JwtAuthenticationFilter`, `SecurityContextHolder` would still be empty, so every authenticated user behind the same office or college NAT IP would share one IP bucket and throttle each other. Placing it right after `JwtAuthenticationFilter` gives us per-user isolation while still rejecting bursts with `429` + `Retry-After` before requests ever reach `DispatcherServlet` or PostgreSQL.

**Follow-up 1**: What broke when you tested Swagger UI with Bucket4j, and how does this scale across multiple servers?
**Trigger**: *"while bypassing `/swagger-ui` and `/actuator` static assets"*
**Spoken Answer**:
When our bucket capacity was set to 2 tokens/sec, loading Swagger UI fired multiple parallel CSS/JS/OpenAPI requests and triggered `429` errors on docs assets. Adding `shouldNotFilter` in `RateLimitFilter` for `/swagger-ui`, `/v3/api-docs`, `/api-docs`, and `/actuator` fixed that. For multi-instance scaling, the current `ConcurrentHashMap<String, Bucket>` is node-local, so we would swap the Bucket4j proxy manager to Redis (Lettuce/Redisson) so all app instances share one distributed bucket state.

---

### Q5 How does stateless JWT RBAC work in `SecurityConfig`?
- **Pillar**: B4
- **Trigger**: *"stateless HMAC-signed JWT authentication (`SessionCreationPolicy.STATELESS`)"*
- **Evaluates**: Spring Security internals and stateless vs stateful auth
- **Study Link**: [C04 Stateless JWT & Share Access](../guide-backend/C04-stateless-jwt-rbac.md)

**Interviewer Question**: Walk me through what happens on a request to `/api/v1/admin/stats` with a Bearer token, and why did you disable CSRF?

**Spoken Answer**:
First, we disable CSRF because browsers only attach cookies automatically—our API expects an explicit `Authorization: Bearer <jwt>` header, which isn't vulnerable to cross-site cookie auto-submission. Second, `SessionCreationPolicy.STATELESS` prevents Spring from creating `HttpSession` objects. On `/api/v1/admin/stats`, `JwtAuthenticationFilter` validates the HMAC signature via `JwtTokenProvider`, loads `UserDetails` via `CustomUserDetailsService`, and stores a `UsernamePasswordAuthenticationToken` with the user's authorities (`ROLE_USER` or `ROLE_ADMIN`) in `SecurityContextHolder`. Then Spring's authorization filter checks `.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")` and returns `403` if the caller isn't an admin.

---

### Q6 How do `READ`, `DOWNLOAD`, and `PUBLIC` share permissions interact?
- **Pillar**: B4
- **Trigger**: *"distinguishing owner, `PUBLIC`, `READ`, and `DOWNLOAD` permissions"*
- **Evaluates**: Authorization logic and horizontal privilege escalation prevention
- **Study Link**: [C04 Stateless JWT & Share Access](../guide-backend/C04-stateless-jwt-rbac.md)

**Interviewer Question**: If Alice shares a file with Bob with `READ` permission, what can Bob do vs. not do, and how do you prevent IDOR attacks?

**Spoken Answer**:
In `ShareService.downloadSharedFile`, we check access in three tiers: first, if the caller is the owner (`userFile.getUser().getId().equals(requester.getId())`) or the file's visibility is `PUBLIC`, access is allowed. Otherwise, we query `fileShareRepository.findByFileIdAndSharedWithUserId(fileId, requester.getId())`. If no row exists, we return `403 Forbidden`—which prevents IDOR by never trusting a raw `fileId` without checking ownership or an explicit share grant. If a share exists with `SharePermission.READ`, `downloadSharedFile` explicitly throws `403` (*"You only have READ permission; DOWNLOAD is not allowed"*); Bob can see the metadata in `/shared-with-me`, while downloading bytes requires `SharePermission.DOWNLOAD`.

---

### Q7 How do dynamic search and async audit logging work?
- **Pillar**: B5
- **Trigger**: *"dynamic multi-filter search via JPA `Specification`" and "`audit_logs` data layer"*
- **Evaluates**: SQL injection safety, JPA Criteria API, and async execution awareness
- **Study Link**: [C05 Dynamic Search & Async Audit](../guide-backend/C05-async-audit-and-search.md)

**Interviewer Question**: How does `FileService.searchFiles` support 8 optional filters safely, and how does `AuditService` avoid slowing down file uploads?

**Spoken Answer**:
Instead of concatenating raw SQL strings, `UserFileSpecification.withFilters` uses JPA `CriteriaBuilder` to build parameterized `Predicate` objects only for non-null filter fields (always scoping by `user_id` first) and passes them with `Pageable` to `JpaSpecificationExecutor.findAll(spec, pageable)`. That prevents SQL injection and keeps pagination at the DB level. For auditing, `AuditLog` stores `user_id` (`ON DELETE SET NULL`), `file_id` (without a hard FK so audit history survives file deletion), `action`, and `ip_address`, and `AuditService.logEvent` is annotated with `@Async` and catches exceptions locally so an audit failure never breaks a user request. *(Note: I also verified in the current codebase that `@EnableAsync` on `FilevaultApplication` and injecting `AuditService` into `FileService`/`AuthService` still need to be wired before events execute asynchronously at runtime.)*

---

### Q8 Why `ResourceRegion` and HTTP `206 Partial Content` instead of `byte[]` or Base64 JSON?
- **Pillar**: B6
- **Trigger**: *"`ResourceRegion` HTTP `206 Partial Content` (`1 MB` chunks)"*
- **Evaluates**: JVM memory management, streaming I/O, and HTTP media protocols
- **Study Link**: [C06 View-Only Multi-Media Previewer](../guide-backend/C06-inline-media-previewer.md)

**Interviewer Question**: You need to preview a 50 MB MP4 video for 100 concurrent users. Why did you choose Spring's `ResourceRegion` with HTTP `206` instead of returning `byte[]` or Base64 inside a JSON response?

**Spoken Answer**:
Returning `byte[]` (`Files.readAllBytes`) would allocate roughly 5 GB of JVM heap across 100 concurrent users and trigger `OutOfMemoryError` or severe GC pauses. Returning Base64 inside JSON is even worse—it inflates payload size by **+33%** and still buffers the whole file in memory on both server and client. By returning `ResourceRegion` with `HttpStatus.PARTIAL_CONTENT` (`206`) and capping each slice at `PREVIEW_CHUNK_SIZE_BYTES = 1 MB` (`Math.min(PREVIEW_CHUNK_SIZE_BYTES, end - start + 1)`), Spring's `ResourceRegionHttpMessageConverter` streams only the requested byte range from disk and writes `Content-Range` automatically—keeping JVM heap usage flat while letting clients seek instantaneously.

**Follow-up 1**: What happens if a client sends `Range: bytes=0-` asking for the entire video?
**Trigger**: *"capping each slice at `1 MB`"*
**Spoken Answer**:
Because we compute `Math.min(PREVIEW_CHUNK_SIZE_BYTES, end - start + 1)`, the server never sends the entire 50 MB in one shot—it returns bytes `0–1048575` (1 MB) with `206 Partial Content` and `Content-Range: bytes 0-1048575/5242880`, and the player fetches subsequent chunks only as playback progresses.

---

### Q9 Why `fetch()` + `Blob` URL instead of putting `?token=<jwt>` in the URL?
- **Pillar**: B6
- **Trigger**: *"a zero-build `fetch()` + `Blob` URL viewer (`viewer.html`)"*
- **Evaluates**: Browser authentication mechanics and token-leak threat modeling
- **Study Link**: [C06 View-Only Multi-Media Previewer](../guide-backend/C06-inline-media-previewer.md)

**Interviewer Question**: When you pasted `/api/v1/shares/<id>/preview` directly into Chrome, it returned `403`. Why not just accept `?token=<jwt>` as a query parameter so `<img>` and `<video>` work directly?

**Spoken Answer**:
Standard address-bar navigation, `<img>`, and `<video>` tags don't attach `Authorization: Bearer <jwt>` headers. However, putting a user's real account JWT in a URL query string (`?token=...`) is a security anti-pattern: URLs are recorded in **browser history**, **reverse-proxy/server access logs**, **network monitoring tools**, and **`Referer` headers**. Instead, `viewer.html` uses JavaScript `fetch()` to attach the JWT safely in the `Authorization` header, converts the response into a temporary local `blob:` URL via `URL.createObjectURL(blob)`, and calls `URL.revokeObjectURL(...)` whenever switching files so browser memory doesn't leak.

**Follow-up 1**: What is the trade-off of using `res.blob()` in `viewer.html`, and how would Netflix/Google Drive do it for a 4 GB movie?
**Trigger**: *"converts the response into a temporary local `blob:` URL"*
**Spoken Answer**:
`res.blob()` downloads the full response into browser RAM before playback starts—clean and secure for files up to ~50 MB, **not** ideal for multi-GB videos. In production at Netflix/Drive scale, the backend issues a **short-lived, single-file signed URL** (valid for 30–60 seconds, like AWS S3 presigned URLs) or a scoped `HttpOnly; Secure; SameSite` cookie so `<video src="...">` itself fires automatic `Range` requests against the CDN or `206` endpoint without touching the user's main JWT.

---

### Q10 Why block `image/svg+xml` and `text/html` on inline preview, and what do `nosniff` and `no-store` do?
- **Pillar**: B6
- **Trigger**: *"XSS MIME blocking (`image/svg+xml`, `text/html`), `nosniff`/`no-store` headers"*
- **Evaluates**: Web application security (Stored XSS, MIME sniffing, caching)
- **Study Link**: [C06 View-Only Multi-Media Previewer](../guide-backend/C06-inline-media-previewer.md)

**Interviewer Question**: You already inspect files with Apache Tika. Why did you still block `image/svg+xml` and `text/html` from inline preview, and why add `X-Content-Type-Options: nosniff` and `Cache-Control: no-store`?

**Spoken Answer**:
Apache Tika confirms a file *really is* an SVG or HTML file—it doesn't mean it's safe to execute! Unlike PNG/JPEG, **SVG is XML that can embed `<script>` tags**. Serving an uploaded `.svg` or `.html` with `Content-Disposition: inline` on your own origin (`localhost:8080`) executes the attacker's JavaScript inside the victim's browser (**Stored XSS**). We normalize `actualMimeType` (stripping `; charset=utf-8`) and reject `BLOCKED_PREVIEW_MIME_TYPES` with `403`. On allowed previews, `X-Content-Type-Options: nosniff` forbids browsers from guessing/re-interpreting content as HTML/JS, and `Cache-Control: no-store` prevents sensitive previews from staying in browser disk cache (unlike `no-cache`, which still writes to disk and only revalidates). Inside `viewer.html`, text files are rendered with `pre.textContent` rather than `innerHTML` to prevent DOM XSS.

---

### Q11 Why is `previewSharedFile` `@Transactional(readOnly = true)`, and does "no-download" actually prevent copying?
- **Pillar**: B6
- **Trigger**: *"`@Transactional(readOnly = true)`"* and *"view-only preview"*
- **Evaluates**: Spring/Hibernate internals and pragmatic security honesty
- **Study Link**: [C06 View-Only Multi-Media Previewer](../guide-backend/C06-inline-media-previewer.md)

**Interviewer Question**: Why mark `previewSharedFile` as `@Transactional(readOnly = true)`, and if a user opens a preview in Chrome, can they still steal the file?

**Spoken Answer**:
Because previewing does **not** increment `downloadCount` or write any row to PostgreSQL, marking the method `readOnly = true` lets Hibernate skip dirty-checking snapshots and allows PostgreSQL to execute in a lighter read-only transaction. As for preventing theft: on the web, **no-download is a UX and policy control, not unbreakable DRM**. `Content-Disposition: inline`, `controlsList="nodownload"`, `draggable = false`, and PDF `#toolbar=0` stop casual Save-As downloads, but bytes must still reach browser RAM to render pixels—so someone can always screenshot or capture the stream via DevTools. Ultra-sensitive enterprise workflows layer server-side page rasterization, dynamic user watermarks, and short-lived expiring access (`IDEA #23`).

---

### Q12 Why add `V2__add_share_expiry` with a partial index and return `410 Gone`?
- **Pillar**: B7
- **Trigger**: *"Evolved `file_shares` via `Flyway` `V2__add_share_expiry.sql` (`TIMESTAMP WITH TIME ZONE` + partial index), enforcing `@Future` input validation, lazy read-time expiration (`410 Gone`)"*
- **Evaluates**: Schema evolution, PostgreSQL indexing, and REST semantics
- **Study Link**: [C07 Expiring Shares & Async Audit](../guide-backend/C07-expiring-shares-and-async-audit.md)

**Interviewer Question**: Why create a new `V2__add_share_expiry.sql` file instead of editing `V1__initial_schema.sql`, why use a partial index, and why enforce expiration lazily on read instead of only using a cron job?

**Spoken Answer**:
Flyway hashes applied migrations in `flyway_schema_history`—editing `V1` causes a checksum mismatch crash at startup, so any schema change must be an immutable `V2__...sql` file. We chose `TIMESTAMP WITH TIME ZONE` to align with UTC `Instant` and added `WHERE expires_at IS NOT NULL` as a PostgreSQL partial index so permanent (`NULL`) shares don't bloat the index. For enforcement, relying solely on an hourly cron job leaves an access window after expiration; checking `share.isExpired()` lazily on every `preview` and `download` guarantees exact-second revocation and returns HTTP `410 Gone` (RFC 9110: resource existed previously and is now expired).

---

### Q13 Why does `@EnableAsync` matter when calling `AuditService` inside `@Transactional(readOnly = true)`?
- **Pillar**: B7
- **Trigger**: *"non-blocking `audit_logs` persistence ... using `@EnableAsync`"*
- **Evaluates**: Spring AOP proxies and transaction thread isolation
- **Study Link**: [C07 Expiring Shares & Async Audit](../guide-backend/C07-expiring-shares-and-async-audit.md)

**Interviewer Question**: `AuditService.logEvent` already had `@Async`. What happens in PostgreSQL if `@EnableAsync` is missing on `FilevaultApplication` when `previewSharedFile` logs an audit event?

**Spoken Answer**:
Without `@EnableAsync`, Spring never creates the AOP proxy around `AuditService`, so `@Async` is silently ignored and `logEvent` executes synchronously on the caller's HTTP thread. Because `previewSharedFile` is `@Transactional(readOnly = true)`, PostgreSQL rejects `auditLogRepository.save(...)` with `cannot execute INSERT in a read-only transaction`—which `AuditService`'s `try/catch` would swallow in logs! With `@EnableAsync`, Spring dispatches `logEvent` onto a background thread that does not inherit the HTTP thread's `ThreadLocal` `readOnly = true` transaction, opening a fresh read-write transaction and saving cleanly. We also pass `UUID`/`String` arguments instead of JPA entities to avoid `LazyInitializationException` across threads.

---

### Q14 Why use PostgreSQL `INSERT ... ON CONFLICT DO UPDATE` instead of Java `synchronized`?
- **Pillar**: B8
- **Trigger**: *"PostgreSQL `INSERT ... ON CONFLICT (sha256_hash) DO UPDATE RETURNING reference_count`"*
- **Evaluates**: Distributed concurrency and database atomicity
- **Study Link**: [C08 CAS Concurrency & Idempotency](../guide-backend/C08-cas-concurrency-and-idempotency.md)

**Interviewer Question**: If two users upload the exact same brand-new file at the exact same millisecond, why not just put `synchronized` on `uploadFile` in Java?

**Spoken Answer**:
`synchronized` only locks threads inside a **single JVM**—the moment you run two Spring Boot instances behind a load balancer, both servers can still race on `findBySha256Hash` and crash with `DataIntegrityViolationException` or suffer Lost Updates on `reference_count`. Even worse, synchronizing `uploadFile` globally would serialize *unrelated* users uploading completely different files! By running `upsertAndReturnRefCount` in `FileContentRepository` before disk storage, PostgreSQL acquires a row-index lock on `sha256_hash` *only*: Thread A inserts `1` and writes the blob, while Thread B pauses on the conflict, gets `2` once Thread A commits, and skips disk I/O completely.

---

### Q15 Why use `@Lock(LockModeType.PESSIMISTIC_WRITE)` during `deleteFile`?
- **Pillar**: B8
- **Trigger**: *"serializing deletions with `@Lock(PESSIMISTIC_WRITE)` (`SELECT ... FOR UPDATE`)"*
- **Evaluates**: Database locking granularity and delete-vs-upload race conditions
- **Study Link**: [C08 CAS Concurrency & Idempotency](../guide-backend/C08-cas-concurrency-and-idempotency.md)

**Interviewer Question**: What race condition does `findByIdForUpdate` prevent during `deleteFile`, and what happens if two threads try to delete the exact same `fileId` simultaneously?

**Spoken Answer**:
`findByIdForUpdate` emits `SELECT ... FROM file_contents WHERE id = ? FOR UPDATE`, locking only that `file_contents` row until `deleteFile` commits. That prevents two simultaneous deletes (Alice and Bob deleting separate `user_files` sharing one blob) from miscounting `reference_count`, and prevents a concurrent upload from incrementing the row while `deleteFile` thinks `reference_count == 0` and unlinks the file from disk. If two threads call `DELETE` on the exact same `fileId` simultaneously, Thread 1 commits the delete; Thread 2's `userFileRepository.delete(userFile); flush();` affects 0 rows, so Hibernate throws `StaleObjectStateException` and rolls back Thread 2—preventing double quota refunds.

---

### Q16 Why put `Idempotency-Key` on `POST /upload` (in PostgreSQL) and not on `DELETE /files/{id}`?
- **Pillar**: B8
- **Trigger**: *"persisting per-user `Idempotency-Key` records (`V3__add_idempotency_keys.sql`)"*
- **Evaluates**: REST semantics, idempotency, and persistence trade-offs
- **Study Link**: [C08 CAS Concurrency & Idempotency](../guide-backend/C08-cas-concurrency-and-idempotency.md)

**Interviewer Question**: Why store `(user_id, idempotency_key)` in PostgreSQL instead of a `ConcurrentHashMap`, and why didn't you add `Idempotency-Key` to `DELETE /files/{id}`?

**Spoken Answer**:
An in-memory `ConcurrentHashMap` loses all keys on server restart and fails behind a load balancer if a retry hits a different instance. Persisting `UNIQUE (user_id, idempotency_key)` in PostgreSQL survives restarts, works across nodes, and scopes keys per user so two users never collide. We normalize (`trim()`) the header identically on lookup and insert inside the same `@Transactional` upload method, returning the original `UploadResponse` on retries without re-writing disk or double-charging quota. We don't need `Idempotency-Key` on `DELETE /files/{id}` because `DELETE` targets one exact `UUID` and is naturally idempotent—retrying it can never delete a second file.

---

### Q17 Why move Bucket4j from `ConcurrentHashMap` to Redis (`LettuceBasedProxyManager`)?
- **Pillar**: B9
- **Trigger**: *"Migrated `Bucket4j` from single-JVM `ConcurrentHashMap` to shared `Redis` via `LettuceBasedProxyManager` with TTL eviction"*
- **Evaluates**: Horizontal scaling, memory leaks, and Redis driver architecture
- **Study Link**: [C09 Redis Caching & Rate Limiting](../guide-backend/C09-redis-caching-and-rate-limiting.md)

**Interviewer Question**: Your `ConcurrentHashMap` rate limiter worked fine in dev. Why move it to Redis with `ExpirationAfterWriteStrategy`, and why does Spring Boot use Lettuce instead of Jedis?

**Spoken Answer**:
A `ConcurrentHashMap` lives inside one JVM's heap—so behind a load balancer with 3 Spring Boot instances, a user gets 3× the allowed rate limit, and anonymous `ip:...` entries leak RAM forever because `ConcurrentHashMap` has no TTL expiration. Moving to `Bucket4jLettuce.casBasedBuilder(connection)` stores buckets in shared Redis and executes token checks via atomic Lua scripts across all nodes, while `ExpirationAfterWriteStrategy` automatically expires inactive buckets. We use Lettuce over Jedis because Lettuce runs on Netty non-blocking I/O—one single connection is thread-safe across all Tomcat threads, whereas Jedis uses blocking I/O and needs a connection pool per thread.

---

### Q18 How do `@Cacheable(sync = true)`, `@CacheEvict`, and `60s` TTL handle Cache Stampede, Penetration & Avalanche?
- **Pillar**: B9
- **Trigger**: *"JSON Cache-Aside caching (`@Cacheable(sync = true)` + `60s` TTL + `@CacheEvict`)"*
- **Evaluates**: Caching patterns and production failure modes
- **Study Link**: [C09 Redis Caching & Rate Limiting](../guide-backend/C09-redis-caching-and-rate-limiting.md)

**Interviewer Question**: Why use both `@CacheEvict` and a 60-second TTL on `getSystemStorageStats()`, and how do you handle Cache Stampede, Cache Penetration, and Cache Avalanche?

**Spoken Answer**:
`@CacheEvict(value = "systemStats", allEntries = true)` on `uploadFile`, `deleteFile`, and `deleteAnyFile` clears outdated ("stale") stats from Redis the instant a file changes through our API, while the 60-second TTL acts as a self-healing safety net if rows are ever updated outside `FileService`. For **Cache Stampede**, setting `sync = true` on `@Cacheable` ensures that if 100 admins refresh right as the TTL expires, only 1 thread queries PostgreSQL while the others wait for the repopulated Redis value. For **Cache Penetration** (repeated misses for non-existent IDs), we use Bloom filters or short-TTL negative caching; for **Cache Avalanche** (thousands of keys expiring simultaneously), we add random jitter to TTLs.

---

### Q19 Why did Spring Boot 4 require an explicit `RedisCacheManager` bean and `@Jacksonized` on `StorageStatsResponse`?
- **Pillar**: B9
- **Trigger**: *"explicit `RedisCacheManager` and `@Jacksonized` DTO deserialization"*
- **Evaluates**: Spring Boot 4 internals and Jackson serialization mechanics
- **Study Link**: [C09 Redis Caching & Rate Limiting](../guide-backend/C09-redis-caching-and-rate-limiting.md)

**Interviewer Question**: What failed when you first added `@EnableCaching`, and why couldn't Jackson deserialize `StorageStatsResponse` from Redis without `@Jacksonized`?

**Spoken Answer**:
In Spring Boot 4's modularized starters, `spring-boot-starter-data-redis` does not pull in `spring-boot-starter-cache` auto-configuration, so `@EnableCaching` threw `NoSuchBeanDefinitionException: No qualifying bean of type 'CacheManager'` (`ERR-009`) until we registered `RedisCacheManager.builder(connectionFactory).cacheDefaults(cacheConfiguration).build()` explicitly in `RedisConfig`. Second, we configured `RedisSerializer.json()` so cached entries are human-readable JSON in `redis-cli` rather than binary Java serialization. Because `StorageStatsResponse` has `final` fields and `@Builder` with no default no-arg constructor, adding `@Jacksonized` tells Lombok to wire `@JsonDeserialize(builder = ...)` so Jackson reconstructs the DTO cleanly on Cache Hits.

---

## Source Evidence Index

| Topic | Verified Relative Path & Symbol | Maps To |
| :--- | :--- | :--- |
| CAS Schema & Indexes | `filevault/src/main/resources/db/migration/V1__initial_schema.sql` (`file_contents`, `user_files`, `file_shares`, `audit_logs`) | B1, B4, B5 / Q1, Q7 / C01, C05 |
| CAS Upload, Dedup & Safe Delete | `filevault/src/main/java/com/filevault/modules/file/service/FileService.java` (`uploadFile`, `deleteFile`, `searchFiles`) | B1, B2, B5 / Q1–Q3, Q7 / C01, C02, C05 |
| Sharded Local Disk Storage | `filevault/src/main/java/com/filevault/modules/file/service/LocalStorageServiceImpl.java` (`store`, `loadAsResource`, `delete`, `resolveSafePath`) | B1 / Q1, Q2 / C01 |
| Magic-Byte Inspection | `filevault/src/main/java/com/filevault/common/util/MimeTypeDetector.java` (`detectMimeType`, `isMimeTypeConsistent`) | B2 / Q3 / C02 |
| Token-Bucket Rate Limiting | `filevault/src/main/java/com/filevault/ratelimit/RateLimitFilter.java`, `RateLimitService.java` | B3 / Q4 / C03 |
| Stateless JWT & Security Chain | `filevault/src/main/java/com/filevault/config/SecurityConfig.java`, `JwtAuthenticationFilter.java` | B4 / Q5 / C04 |
| Granular Share & Public Access | `filevault/src/main/java/com/filevault/modules/share/service/ShareService.java`, `ShareController.java` | B4 / Q6 / C04 |
| Audit Trail Entity & Service | `filevault/src/main/java/com/filevault/modules/audit/service/AuditService.java`, `FilevaultApplication.java` | B5 / Q7 / C05 |
| Inline Multi-Media Previewer & Range Streaming | `ShareService.java` (`BLOCKED_PREVIEW_MIME_TYPES` L44, `previewSharedFile` L315), `ShareController.java` (`PREVIEW_CHUNK_SIZE_BYTES` L61, `previewSharedFile` L179, `buildPreviewResponse` L249), `SecurityConfig.java` (L102), `RateLimitFilter.java` (L89), `static/viewer.html` | B6 / Q8–Q11 / C06 |
| Expiring Share Links & Live Async Audit | `V2__add_share_expiry.sql` (`L7–L15`), `FileShare.java` (`isExpired` `L118`), `ShareRequest.java` (`@Future` `L49`), `FilevaultApplication.java` (`@EnableAsync`), `ShareService.java` (`L237–L376`), `AdminController.java` (`getAuditLogs` `L140`) | B7 / Q12–Q13 / C07 |
| CAS Concurrency & Idempotency-Key | `V3__add_idempotency_keys.sql` (`L7–L18`), `IdempotencyKey.java`, `IdempotencyKeyRepository.java`, `FileContentRepository.java` (`upsertAndReturnRefCount`, `findByIdForUpdate`), `FileService.java` (`L119–L285`, `L384–L420`), `FileController.java` (`L87–L98`) | B8 / Q14–Q16 / C08 |
| Redis Caching & Distributed Rate Limiting | `docker-compose.yml` (`filevault_redis`), `pom.xml` (`bucket4j_jdk17-lettuce:8.23.0`), `RedisConfig.java` (`cacheManager`, `bucket4jProxyManager`), `RateLimitService.java`, `StorageStatsResponse.java` (`@Jacksonized`), `AdminService.java` (`@Cacheable`, `@CacheEvict`), `FileService.java` (`@CacheEvict`) | B9 / Q17–Q19 / C09 |
