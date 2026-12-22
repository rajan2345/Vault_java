# 🛠️ Secure File Vault — Tech Stack Decisions ("Why This & Why Not Alternatives?")

> 📌 **Purpose**: Your SDE-1 interview cheat sheet for *"Why did you choose X instead of Y?"*.  
> Every time we add a new library, Spring Boot mechanism, or architectural pattern from [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md), we append its trade-off table here.

---

## 1. Core Platform & Language

| Choice | Why We Chose It | Why Not the Alternative? | Interview One-Liner |
| :--- | :--- | :--- | :--- |
| **Java 27 + Spring Boot 4** | Strong static typing, mature enterprise ecosystem (Spring Security, Data JPA, Validation, Actuator), high-throughput thread/stream handling, and industry-standard backend demand for SDE-1 roles. | **Node.js / Express**: Single-threaded event loop is great for I/O, but weak static types without TS and less structured enterprise security/DI.<br>**Python / Django**: Slower CPU-bound hashing/streaming throughput and weaker compile-time safety. | *"We chose Java + Spring Boot for strong compile-time safety, mature filter-chain security, and clean dependency injection."* |
| **PostgreSQL 16** | Full ACID transactions, foreign keys (`ON DELETE RESTRICT` protecting CAS blobs), `UNIQUE` indexes (`sha256_hash`), composite indexes, and `CHECK` constraints. | **MongoDB (NoSQL)**: Lacks multi-table relational integrity (`ON DELETE RESTRICT` between `user_files` and `file_contents`) and rigid schema constraints needed for quota & reference-count accuracy. | *"CAS reference counting and quota enforcement require ACID transactions and `ON DELETE RESTRICT` foreign keys—relational PostgreSQL fits better than NoSQL."* |
| **Flyway (`V1__initial_schema.sql`)** | Version-controlled, repeatable SQL migrations (`DDL`) reviewed in Git and applied deterministically on startup. | **`spring.jpa.hibernate.ddl-auto=update`**: Can silently alter or fail on production columns/constraints and cannot safely manage custom `CHECK` constraints or `pgcrypto` extensions. | *"Hibernate handles DML queries, while Flyway owns immutable, versioned DDL migrations."* |

---

## 2. Persistence, Security & File Processing

| Choice | Why We Chose It | Why Not the Alternative? | Interview One-Liner |
| :--- | :--- | :--- | :--- |
| **Spring Data JPA + `Specification`** | Eliminates CRUD boilerplate (`JpaRepository`) and builds parameterized, SQL-injection-safe dynamic `WHERE` queries (`UserFileSpecification`) with DB-level `Pageable`. | **Raw JDBC**: Verbose `ResultSet` mapping and manual dynamic SQL string building.<br>**String-concatenated JPQL**: Brittle and error-prone with 8 optional search filters. | *"Spring Data JPA `Specification` gives us type-safe, parameterized dynamic search without SQL injection risks."* |
| **Stateless JWT (JJWT) + `BCrypt`** | Zero server-side `HttpSession` state (`SessionCreationPolicy.STATELESS`), easy horizontal scaling behind a load balancer, and salted `BCrypt` password hashing. | **Stateful Server Sessions (`JSESSIONID`)**: Requires sticky sessions or shared session store across nodes.<br>**SHA-256 for passwords**: Too fast; vulnerable to GPU brute-force compared to adaptive `BCrypt`. | *"Stateless JWTs let any backend instance verify callers independently without a central session lookup."* |
| **Bucket4j (Token Bucket)** | Lock-free atomic token consumption (`tryConsumeAndReturnRemaining`), smooth burst handling, and standard `Retry-After` nanosecond calculation. | **Fixed-Window Counter in `HashMap`**: Suffers from boundary-burst spikes (2× traffic across minute boundaries) and thread-safety race conditions. | *"Bucket4j avoids fixed-window boundary spikes and gives us exact `Retry-After` headers."* |
| **Apache Tika (`MimeTypeDetector`)** | Inspects binary magic bytes using an `8 KB` `BufferedInputStream.mark(8192)`/`reset()` window without loading whole files into RAM. | **Checking `.pdf` / `.jpg` filename extension or `Content-Type` header**: Trivially spoofed by renaming `malware.sh` to `photo.jpg`. | *"We never trust extensions or client headers; Tika inspects the leading magic bytes in an 8 KB stream window."* |
| **Streaming `Resource` / `ResourceRegion`** | Streams file bytes from disk in small chunks directly to the HTTP output stream, keeping JVM heap usage flat under concurrent downloads/previews. | **`byte[]` / `Files.readAllBytes()`**: Loads entire 50 MB files into JVM heap per user, causing `OutOfMemoryError` under concurrency. | *"Streaming via `Resource` and `ResourceRegion` keeps heap memory constant regardless of file size or concurrent users."* |
| **OpenAPI 3 (`springdoc`)** | Auto-generates live interactive Swagger UI and `/v3/api-docs` JSON directly from controller/DTO annotations. | **Hand-written static Markdown/Postman docs**: Quickly drifts out of sync with real endpoints. | *"Code-first OpenAPI keeps API docs and future SDK generation in sync with the actual controllers."* |

---

## 3. Feature-by-Feature Additions (From `IDEA.md`)

### Idea #1: View-Only Multi-Media Content Previewer
| Choice | Why We Chose It | Why Not the Alternative? | Interview One-Liner |
| :--- | :--- | :--- | :--- |
| **`ResourceRegion` + `HttpRange` (`206 Partial Content`)** | Streams 1 MB byte ranges directly from disk for `audio/*` and `video/*`, enabling instant playback & seeking with flat JVM memory. | **`byte[]` / `Files.readAllBytes()`** or **always `200 OK`**: `byte[]` causes OOM under concurrency; `200 OK` breaks `<video>`/`<audio>` scrubbing. | *"We use Spring's `ResourceRegion` with HTTP `206 Partial Content` so media players can seek without loading entire videos into heap."* |
| **`ContentDisposition.inline()` + `nosniff` + `no-store`** | Tells browsers to render PDFs/images/GIFs/text inside the tab without a Save-As prompt while blocking MIME sniffing and disk caching. | **Base64 JSON** or **`attachment()`**: Base64 adds 33% bloat and RAM pressure; `attachment()` forces downloads. | *"`Content-Disposition: inline` streams binary media natively, hardened with `nosniff`, `no-store`, and SVG/HTML XSS blocking."* |
| **Static `viewer.html` (`fetch` + `Blob` URL)** | Zero-build popup/new-tab UI that attaches `Authorization: Bearer <jwt>` cleanly without leaking tokens in query strings. | **React SPA** (overkill for backend-first repo) or **`?token=` query param** (leaks JWTs in logs/history). | *"Our static viewer uses `fetch()` with Bearer headers and `URL.createObjectURL` so JWTs never appear in URLs."* |

### Idea #12: Expiring Share Links & Live `@EnableAsync` Audit Trail
| Choice | Why We Chose It | Why Not the Alternative? | Interview One-Liner |
| :--- | :--- | :--- | :--- |
| **Flyway `V2__add_share_expiry.sql`** | Immutable, versioned schema evolution (`flyway_schema_history` checksum verified). | **Editing `V1` directly**: Breaks Flyway checksum validation and fails on existing DBs. | *"Never edit an applied Flyway migration; always add `V2__...sql` for zero-surprise schema evolution."* |
| **PostgreSQL Partial Index (`WHERE expires_at IS NOT NULL`)** | Indexes only shares that actually expire, keeping index size smaller and writes faster. | **Full index including millions of `NULL` rows**: Wastes RAM/disk and slows inserts. | *"A PostgreSQL partial index only tracks expiring shares, keeping cleanup queries fast without bloating storage."* |
| **Read-time Expiry Check + HTTP `410 Gone`** | Enforces exact-second expiration with no cron lag; semantically distinguishes expired grants. | **Cron-only deletion**: Leaves an access window between expiry and the next cron tick. | *"Lazy read-time expiry gives exact-second revocation, and `410 Gone` tells clients the grant expired."* |
| **`@EnableAsync` + `@Async` (`AuditService`)** | Offloads audit `INSERT`s to a background executor via Spring AOP proxy so API latency stays low. | **Synchronous audit write inside request**: Adds DB write latency and couples audit failures to user actions. | *"Spring `@Async` requires `@EnableAsync` to create the AOP proxy that moves audit writes off Tomcat's request thread."* |

### Idea #28: CAS Concurrency Race Protection & `Idempotency-Key`
| Choice | Why We Chose It | Why Not the Alternative? | Interview One-Liner |
| :--- | :--- | :--- | :--- |
| **PostgreSQL `INSERT ... ON CONFLICT DO UPDATE`** | Atomic across multiple app instances; eliminates both `DataIntegrityViolationException` races and read-modify-write Lost Updates. | **Java `synchronized`** (single-JVM only) or **JPA `findBy` + `save`** (lost update & unique crash). | *"We use PostgreSQL `ON CONFLICT DO UPDATE` so concurrent identical uploads increment `reference_count` atomically without JVM locks."* |
| **JPA `@Lock(LockModeType.PESSIMISTIC_WRITE)`** | Emits `SELECT ... FOR UPDATE` on `file_contents` during delete so `reference_count == 0` checks cannot race with concurrent uploads. | **Java `decrementRefCount()` without row lock**: Risks deleting a physical blob while another thread just referenced it. | *"`PESSIMISTIC_WRITE` serializes ref-count decrements per hash so physical deletion never races with a concurrent upload."* |
| **DB-Backed `Idempotency-Key` (`UNIQUE (user_id, idempotency_key)`)** | Survives server restarts, works across load-balanced nodes, and isolates keys per user. | **In-memory `ConcurrentHashMap`**: Lost on restart and fails behind a load balancer. | *"Storing `(user_id, idempotency_key)` in PostgreSQL makes upload retries safe even across server restarts."* |

### Idea #17: Redis Distributed Caching & Distributed Rate Limiting
| Choice | Why We Chose It | Why Not the Alternative? | Interview One-Liner |
| :--- | :--- | :--- | :--- |
| **Redis + Spring `@Cacheable` / `@CacheEvict`** | Sub-millisecond shared RAM cache across all app instances, automatic JSON serialization, and clean TTL/eviction. | **JVM `ConcurrentHashMap` / Caffeine**: Each server holds a separate stale copy and loses cache on restart. | *"We use Redis Cache-Aside (`@Cacheable` + TTL + `@CacheEvict`) so horizontal nodes never serve stale stats."* |
| **Bucket4j `LettuceBasedProxyManager` (Redis Lua)** | Atomic cross-node token-bucket enforcement + automatic TTL eviction for inactive IPs. | **Local `ConcurrentHashMap`** (leaks memory & doubles limits on 2 nodes) or **SQL table** (too slow per request). | *"Redis-backed Bucket4j uses atomic Lua scripts so rate limits stay accurate across multiple servers with automatic TTL cleanup."* |

### Idea #27: HTTP Conditional Caching (`ETag` + `304 Not Modified`)
| Choice | Why We Chose It | Why Not the Alternative? | Interview One-Liner |
| :--- | :--- | :--- | :--- |
| **Strong `ETag` (SHA-256) + `ServletWebRequest.checkNotModified`** | Exact byte-level fingerprint already stored in CAS; returns `304 Not Modified` with 0 body bytes. | **`Last-Modified` header**: Only 1-second resolution and sensitive to server clock skew. | *"We reuse our CAS SHA-256 hash as a strong `ETag` so repeat public fetches short-circuit with `304 Not Modified`."* |
