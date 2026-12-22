# Secure File Vault — Future Feature Ideas & Master Checklist

> 💡 **Purpose**: A living backlog of product and architectural ideas to extend the Secure File Vault beyond the core 59-step MVP.

---

## ✅ Master Implementation Checklist (At-a-Glance Status)

| # | Feature Idea | Status |
| :--- | :--- | :--- |
| **#1** | View-Only Multi-Media Content Previewer (`READ` + `206` Range + `viewer.html`) | **[x] Done** *(2026-12-12)* |
| **#12** | Expiring Share Links (`V2` Migration + `410 Gone`) & Live `@EnableAsync` Audit Trail *(Part 1)* | **[x] Done** *(2026-12-16)* |
| **#28** | CAS Upload Concurrency Race Protection & `Idempotency-Key` | **[x] Done** *(2026-12-19)* |
| **#17** | Redis Distributed Caching (`@Cacheable`/`@CacheEvict`) & Distributed Rate Limiting | **[x] Done** *(2026-12-22)* |
| **#27** | HTTP Conditional Caching (`ETag` + `304 Not Modified` + `immutable`) | [ ] Next (#1 in SDE-1 Order) |
| **#20** | Enterprise Testing Pyramid (`JUnit 5` + `Mockito` + `Testcontainers`) & CI/CD | [ ] Next (#4 in SDE-1 Order) |
| **#3** | Cloud Object Storage (AWS S3 / MinIO) + Presigned URLs | [ ] Planned (#5 in SDE-1 Order) |
| **#6** | Soft Delete, Trash Bin & `@Scheduled` Background Garbage Collector | [ ] Planned (#6 in SDE-1 Order) |
| **#10** | Refresh Tokens, Redis JWT Blacklist, 2FA/TOTP & OAuth2 Login | [ ] Planned (#7 in SDE-1 Order) |
| **#16** | Customer Webhooks & Transactional Outbox Pattern | [ ] Planned (#8 in SDE-1 Order) |
| **#24** | Cryptographic Proof-of-Integrity & Hash-Chained Audit Ledger ("Digital Notary") | [ ] Planned (#9 Standout!) |
| **#23** | Self-Destructing "Zero-Retention" KYC Dropzone (EXIF Strip + Watermark) | [ ] Planned (#10 Standout!) |
| **#19** | Observability Stack (OpenTelemetry + Prometheus + Grafana + Loki) | [ ] Planned |
| **#2** | Production Load, Stress & 1M-Request Benchmark Testing (k6 / JMeter) | [ ] Planned |
| **#4** | Chunked Resumable Multipart Uploads & Sub-File Block Dedup | [ ] Planned |
| **#5** | File Versioning & Instant Rollback History | [ ] Planned |
| **#7** | Event-Driven Async Media Pipeline (Kafka / RabbitMQ / Redis Streams) | [ ] Planned |
| **#8** | Encryption at Rest (AES-256-GCM Envelope Encryption + KMS) | [ ] Planned |
| **#9** | Automated Virus & Malware Scanning (ClamAV Docker) | [ ] Planned |
| **#11** | Developer API Keys (`fv_live_...` Scoped Tokens) | [ ] Planned |
| **#13** | Full-Text Search & Tagging (`file_tags` + PostgreSQL `tsvector`) | [ ] Planned |
| **#14** | Multi-Tenant Organizations / Team Workspaces | [ ] Planned |
| **#15** | Usage Metering, Plan Tiers & Stripe Billing | [ ] Planned |
| **#18** | Transactional Email Service (SMTP / Mailpit) | [ ] Planned |
| **#21** | Universal Embeddable Storage BaaS Plugin (`UploadThing` / `Cloudinary` Model) | [ ] Planned |
| **#22** | Zero-Trust AI / RAG Document Firewall (Semantic PII Pseudonymization) | [ ] Planned |
| **#25** | Deep Polyglot Threat Firewall & PDF Sanitizer (CDR) | [ ] Planned |
| **#26** | One-Click Compliance Pack Exporter (SOC2 / HIPAA / DPDP) | [ ] Planned |

---

## 🎯 Recommended SDE-1 Interview Order (Why Build in This Exact Sequence?)

Based on real 2025–2026 Java/Spring Boot SDE-1 interviews, interviewers focus heavily on **Concurrency, Caching (Redis + HTTP), Testing (Mockito + Testcontainers), Cloud Storage (`S3` Presigned URLs), and Reliability Patterns**:

1. **`#28` CAS Concurrency Race Protection & `Idempotency-Key`** *(1–2 files)* — Directly answers the #1 concurrency question interviewers ask on your CAS project (*"What happens when two users upload the exact same brand-new file at the exact same millisecond?"* + idempotent retries!).
2. **`#17` Redis Distributed Caching & Rate Limiting** *(Docker + Spring Cache)* — Covers Cache-Aside (`@Cacheable` / `@CacheEvict`), TTLs, Cache Stampede/Penetration, and upgrading Bucket4j from single-JVM `ConcurrentHashMap` to Redis.
3. **`#27` HTTP Conditional Caching (`ETag` + `304 Not Modified`)** *(1 file)* — Connects SHA-256 immutability to HTTP browser/CDN caching (`ETag`, `If-None-Match`, `Cache-Control: immutable`).
4. **`#20` Testing Pyramid (`JUnit 5`, `Mockito`, `Testcontainers`) + GitHub Actions CI** — Proves you write isolated unit tests + real Docker PostgreSQL integration tests (never fake H2 shortcuts!).
5. **`#3` S3 / MinIO + Presigned URLs** — Uses your existing `StorageService` interface (Dependency Inversion!) to stream directly to object storage without overloading Spring Boot Tomcat threads.
6. **`#6` Soft Delete + `@Scheduled` Trash GC** — Covers cron jobs, idempotent cleanup, and database N+1 / batching pitfalls.
7. **`#10` Refresh Tokens + Redis JWT Revocation** — Answers *"How do you force-logout a stolen stateless JWT?"*
8. **`#16` Transactional Outbox & Signed Webhooks** — Covers the Dual-Write problem and exponential backoff retries.
9. **`#24` / `#23` Standout Novel Feature (Digital Notary or KYC Dropzone)** — Gives your project a memorable *"Fix My Itch"* differentiator no clone has!

---

## [x] 💡 Idea #1: View-Only Content Previewer for `READ` Permission (Google Drive-Style "Viewer Mode")

- **Date Added**: 2026-12-02
- **Status**: Completed (2026-12-12) — `ShareService`, `ShareController`, `SecurityConfig`, `RateLimitFilter`, `static/viewer.html`

### 1. The Problem Today
Currently, `SharePermission` has two levels:
- **`READ`**: Allows the recipient to see the file's metadata in `GET /api/v1/shares/shared-with-me`, but blocks viewing the actual contents (`GET /api/v1/shares/{fileId}/download` returns `403 Forbidden`).
- **`DOWNLOAD`**: Allows downloading the raw file via `Content-Disposition: attachment`.

There is no middle ground where Bob can **view the contents** of a text file, PDF, or image in an inline viewer **without** being granted full `DOWNLOAD` rights.

### 2. The Proposed Feature
Build a **read-only Content Previewer / Viewer** (similar to Google Drive's *"Viewer — disable download, print, and copy"* mode) that lets users with `SharePermission.READ` inspect **all media types** (text, code, JSON, images, GIFs, audio, video, and PDFs) safely without allowing downloads or edits.

### 3. Technical Implementation Plan (Backend + Built-In Browser Viewer)

#### A. New Preview Endpoint (`ShareController` & `ShareService`)
- **Route**: `GET /api/v1/shares/{fileId}/preview`
- **Authorization**:
  - Allowed for: File Owner, `FileVisibility.PUBLIC`, or any recipient with `SharePermission.READ` **or** `SharePermission.DOWNLOAD`.
  - Unlike `/download`, this endpoint **does NOT** require `SharePermission.DOWNLOAD` (and does not increment `downloadCount`).

#### B. Media-Aware Preview Modes Based on `actualMimeType`
1. **Text / Code / Markdown / JSON Preview (`text/*`, `application/json`, `application/xml`)**:
   - Stream/return UTF-8 text (e.g., capped at **100 KB** in JSON `FilePreviewResponse` with `truncated: true/false`, or `Content-Disposition: inline; text/plain; charset=utf-8` when opened directly in a browser tab).
2. **Images, GIFs & PDFs (`image/png`, `image/jpeg`, `image/webp`, `image/gif`, `application/pdf`)**:
   - Stream with **`Content-Disposition: inline`** instead of `attachment` so the browser renders them directly inside a new tab, `<img>`, or `<iframe>` instead of prompting "Save As".
3. **Audio & Video Streaming (`audio/*`, `video/*` — e.g. MP3, WAV, MP4, WebM)**:
   - Stream with **`Content-Disposition: inline`** **plus HTTP `206 Partial Content` (`Range` / `Accept-Ranges: bytes`)** support via Spring's `ResourceRegion` so `<video>` and `<audio>` players can buffer and scrub/seek smoothly without downloading the whole file upfront!

#### C. Lightweight Built-In Google Drive-Style Popup / New-Tab Viewer (`/viewer.html`)
- **Why**: `curl` only prints raw bytes in the terminal, and Swagger UI is an API tester rather than a media viewer.
- **Solution**: Serve a tiny zero-dependency static page in `src/main/resources/static/viewer.html` (or open `/api/v1/shares/{fileId}/preview` in a new tab when using `inline` media) that renders a clean dark modal/viewer for:
  - **Images / GIFs**: `<img>`
  - **Audio / Video**: `<audio controls controlsList="nodownload">` / `<video controls controlsList="nodownload" oncontextmenu="return false">`
  - **PDF**: `<iframe>` with `#toolbar=0`
  - **Text / JSON / Code**: Read-only `<pre>` viewer

#### D. Security Hardening for Inline Previews
- **Block Executable / Active Content**: Never allow `inline` preview for `text/html`, `image/svg+xml`, or executables (`application/x-msdownload`), because rendering uploaded HTML/SVG inline can trigger **Stored XSS** attacks!
- **Headers**:
  - `X-Content-Type-Options: nosniff`
  - `Content-Security-Policy: default-src 'none'; media-src 'self'; img-src 'self'; style-src 'unsafe-inline';` (or `sandbox;` on raw file streams)
  - `Cache-Control: no-store` (prevents sensitive previews from lingering in browser disk cache).

#### D. Important Security Reality Check (Great Interview Talking Point!)
- On the web, **anything a browser can visually display can technically be screenshotted or captured via browser DevTools**.
- Therefore, "View-Only / No Download" is a **UX & policy control** (preventing casual downloads and disabling `attachment` + download buttons), not unbreakable DRM. True protection for ultra-sensitive documents would require server-side rasterization (converting pages to watermarked images) or enterprise DRM.

---

## 🚀 Idea #2: Production-Scale Load, Stress & 1-Million-Request Testing

- **Date Added**: 2026-12-02
- **Status**: Planned / Production Readiness

### 1. Goal
Validate that the Secure File Vault can sustain high concurrency and **1,000,000+ requests** (uploads, deduplication hits, downloads, searches, and auth) without memory leaks (`OutOfMemoryError`), database pool exhaustion, or race conditions.

### 2. Recommended Load-Testing Stack
- **k6** (JavaScript load scripts — lightweight and fast) or **Gatling** / **Apache JMeter**.
- **Observability**: Monitor JVM heap, GC pauses, HikariCP active connections, and HTTP latency via `/actuator/metrics` (or **Prometheus + Grafana**).

### 3. Production Bottlenecks & Hardening Checklist Before Running 1M Tests

| Component | Current MVP Behavior | What to Upgrade / Watch at 1M Scale |
| :--- | :--- | :--- |
| **1. `RateLimitService` Cache** | In-memory `ConcurrentHashMap` (unbounded). | Under 1M unique IPs, an unbounded map can fill JVM RAM. Switch to **Caffeine** (with `maximumSize` + `expireAfterAccess`) or **Redis + Bucket4j** for distributed rate limiting. |
| **2. `AdminService.getSystemStorageStats()`** | Calls `userRepository.findAll().stream()...` in Java. | Loading 1M `User` rows into RAM will OOM. Replace with a single JPQL query: `SELECT COALESCE(SUM(u.usedStorageBytes), 0L) FROM User u`. |
| **3. Concurrent CAS Upload Race** | Checks `findBySha256Hash(hash)` then inserts `FileContent`. | If two users upload the exact same *new* file in the same millisecond, one hits `UNIQUE` constraint on `sha256_hash`. Add retry/upsert handling on `DataIntegrityViolationException`. |
| **4. HikariCP & PostgreSQL** | `maximum-pool-size: 10`. | Tune `maximum-pool-size` and PostgreSQL `max_connections` based on CPU cores and load test metrics (`p95`/`p99` latency). |
| **5. Storage Backend** | Local disk (`LocalStorageServiceImpl`) with `xx/yy/<hash>` sharding. | Benchmark 100k+ files in `xx/yy/` sharding, and optionally implement `S3StorageServiceImpl` (MinIO / AWS S3) using the existing `StorageService` interface. |
| **6. BCrypt Cost Factor** | Cost factor `12` (~100–250 ms CPU per login/register). | Intentionally slow for security—expect auth endpoints to be CPU-bound under massive login bursts; benchmark with realistic login vs. JWT-authenticated ratios. |

---

# 🏢 Standalone SaaS Startup & System Design Mastery Roadmap

> **Goal**: Turn Secure File Vault from a strong backend MVP into a **production-grade SaaS startup** that teaches you every pillar of modern backend web development & distributed systems design.

---

## Tier 1: Distributed Storage & System Design Mastery (Dropbox / S3 Scale)

### 💡 Idea #3: Cloud Object Storage (AWS S3 / MinIO) + Presigned URLs
- **The Feature**: Implement `S3StorageServiceImpl implements StorageService` using **MinIO** (self-hosted S3 in Docker) or AWS S3. Instead of routing 2 GB uploads/downloads *through* your Spring Boot RAM/bandwidth, Spring Boot generates a short-lived **Presigned URL** (valid for 5 minutes) and lets the client upload/download **directly to/from S3**.
- **What It Teaches**: Dependency Inversion in action, Presigned cryptographic URLs, offloading I/O bandwidth from API servers, S3 object key sharding.

### 💡 Idea #4: Chunked, Resumable Uploads & Chunk-Level Deduplication
- **The Feature**: Split huge files (e.g., 5 GB videos) into fixed 4 MB chunks (or variable chunks via Content-Defined Chunking). Before uploading, the client sends a `POST /prepare-upload` manifest of chunk SHA-256 hashes. The backend replies with *only* the missing chunks (`file_versions` + `chunks` + `version_chunks` manifest tables).
- **What It Teaches**: How Dropbox/Google Drive achieve **instant resume** after Wi-Fi drops, partial/delta deduplication (only modified 4 MB chunks are re-uploaded when editing a file!), and ACID metadata manifests vs. blob storage.

### 💡 Idea #5: File Versioning & Conflict Resolution
- **The Feature**: Introduce a `file_versions` table (`v1`, `v2`, `v3`) instead of blocking duplicate filenames or overwriting files. Users can view version history, roll back to `v1` instantly (because CAS keeps old chunks!), or auto-rename conflicting concurrent uploads (`report (Conflicted Copy).pdf`).
- **What It Teaches**: Immutable data modeling, optimistic locking (`@Version` in JPA), handling concurrent writes gracefully.

### 💡 Idea #6: Soft Delete ("Trash Bin"), Retention Policy & Scheduled Garbage Collection
- **The Feature**: Deleting a file sets `deleted_at` and moves it to Trash (allowing 30-day undo/restore). A Spring **`@Scheduled`** background cron job sweeps expired Trash items, decrements `reference_count`, and purges `reference_count == 0` blobs (Mark-and-Sweep Garbage Collection).
- **What It Teaches**: Soft deletes vs. hard deletes, background cron workers (`@Scheduled`), safe asynchronous storage reclamation.

### 💡 Idea #7: Event-Driven Async Processing Pipeline (Kafka / RabbitMQ / Redis Streams)
- **The Feature**: On `file.uploaded`, publish an event to a message broker (**RabbitMQ / Kafka / Redis Streams**). Separate background workers automatically:
  1. Generate image thumbnails (`200x200` previews).
  2. Strip sensitive GPS/EXIF metadata from photos for privacy.
  3. Extract searchable text from PDFs.
- **What It Teaches**: Asynchronous microservice decoupling, producer-consumer queues, Dead Letter Queues (DLQ) for failed jobs, backpressure.

---

## Tier 2: Enterprise Security, Auth & Compliance

### 💡 Idea #8: Encryption at Rest (AES-256-GCM Envelope Encryption + KMS)
- **The Feature**: Encrypt every physical CAS blob on disk using **AES-256-GCM** so even if an attacker steals the physical hard drive or S3 bucket, the files are unreadable noise. Manage master keys using **HashiCorp Vault** (Docker) or AWS KMS (**Envelope Encryption**: Master Key encrypts Data Encryption Keys).
- **What It Teaches**: Symmetric vs. asymmetric encryption, Envelope Encryption, KMS secret rotation, trade-off between **convergent encryption** and CAS deduplication!

### 💡 Idea #9: Automated Virus & Malware Scanning (ClamAV Integration)
- **The Feature**: Upload new blobs to a temporary `quarantine/` stage first. An async worker streams the bytes to a **ClamAV (`clamd`)** Docker container via TCP. Only `CLEAN` files move into permanent storage; `INFECTED` files are immediately purged and logged in `audit_logs`.
- **What It Teaches**: Zero-trust file ingestion, socket communication to external security daemons, state machines (`PENDING_SCAN` $\rightarrow$ `CLEAN` / `QUARANTINED`).

### 💡 Idea #10: Refresh Tokens, Token Revocation (Redis), 2FA/TOTP & OAuth2 Login
- **The Feature**:
  - Short-lived Access Tokens (15 min) + long-lived rotating **Refresh Tokens** (stored hashed in DB/Redis) so users can click *"Log out of all devices"*.
  - **JWT Blacklist** in Redis for immediate revocation before expiry.
  - **2FA / MFA** using TOTP Authenticator Apps (Google Authenticator QR codes).
  - **"Sign in with Google / GitHub"** via `spring-boot-starter-oauth2-client`.
- **What It Teaches**: Complete modern IAM (Identity & Access Management), token rotation security, stateful revocation vs. stateless JWTs.

### 💡 Idea #11: Developer API Keys (`fv_live_...` Scoped Tokens)
- **The Feature**: Let users generate API keys so scripts/CI pipelines can upload files without logging in interactively. Display the raw key **once** on creation, store only its SHA-256 hash in PostgreSQL, attach scopes (`files:read`, `files:write`, `vault:admin`), and track `lastUsedAt`.
- **What It Teaches**: Custom Spring Security `OncePerRequestFilter` supporting *both* `Authorization: Bearer <jwt>` and `X-API-Key: fv_live_...`, scoped authorization, secret hashing.

### [x] 💡 Idea #12: Expiring Share Links + Complete `@EnableAsync` Audit Wiring *(Part 1 Completed 2026-12-16)*
- **Completed**:
  - Flyway `V2__add_share_expiry.sql` (`expires_at` + partial index), `FileShare.isExpired()`, `@Future` validation, HTTP `410 Gone` on expired shares, and filtering expired grants from `/shared-with-me`.
  - Activated `@EnableAsync` on `FilevaultApplication`, wired `AuditService.logEvent(...)` into `ShareService` & `FileService`, and exposed `GET /api/v1/admin/audit-logs`.
- **Optional Part 2 (Future)**: Add `maxDownloads` + `passwordHash` + opaque random tokens to public share links.

### 💡 Idea #13: Full-Text Search & File Tagging (`file_tags` + PostgreSQL `tsvector` / Elasticsearch)
- **The Feature**: Expose the `file_tags` table we already created in `V1__initial_schema.sql`! Add endpoints to tag/untag files (`#tax`, `#invoice`), plus full-text search across filenames, tags, and extracted PDF text using PostgreSQL GIN indexes (`tsvector`) or **Elasticsearch**.
- **What It Teaches**: Inverted indexes, full-text search ranking, tag filtering in `UserFileSpecification`.

---

## Tier 3: Multi-Tenancy, Billing & SaaS Platform Engine

### 💡 Idea #14: Organizations / Team Workspaces & Multi-Tenant RBAC
- **The Feature**: Upgrade from single-user vaults to **B2B Team Workspaces** (`Organization`, `OrganizationMember`, workspace roles: `OWNER`, `ADMIN`, `EDITOR`, `VIEWER`, email invitations, and shared team storage pools).
- **What It Teaches**: Multi-tenant database design (Row-Level Security / `tenant_id` scoping via `TenantContext` `ThreadLocal`), invitation token workflows.

### 💡 Idea #15: SaaS Subscriptions & Stripe Billing Integration
- **The Feature**: Monetize the platform with tiers (**Free: 10 MB**, **Pro: 100 GB (\$9/mo)**, **Business: 1 TB**):
  - Create **Stripe Checkout** & Customer Portal endpoints.
  - Build a bulletproof **`POST /api/v1/webhooks/stripe`** endpoint verifying `Stripe-Signature` HMAC headers.
  - Use **Redis Idempotency Keys** so duplicate Stripe webhook retries never double-credit quota or double-charge users!
  - Dynamically update `user.storageQuotaBytes` when `invoice.payment_succeeded` or `customer.subscription.deleted` arrives.
- **What It Teaches**: Third-party payment SDKs, webhook security, distributed idempotency patterns, eventual consistency in billing.

### 💡 Idea #16: Customer Webhooks & Transactional Outbox Pattern
- **The Feature**: Let startup customers register webhook URLs to receive real-time events (`file.uploaded`, `file.infected`, `file.shared`). Guarantee delivery using the **Transactional Outbox Pattern** (save event in DB inside the same transaction $\rightarrow$ worker sends HTTP POST with **`X-Vault-Signature` HMAC-SHA256** + exponential backoff retries).
- **What It Teaches**: Dual-write problem solved cleanly, Outbox pattern, webhook signing, exponential backoff with jitter.

### [x] 💡 Idea #17: Distributed Caching & Rate Limiting with Redis *(Completed 2026-12-22)*
- **Completed**:
  - Added `redis:7-alpine` (`filevault_redis`) in `docker-compose.yml`, `spring-boot-starter-data-redis` + `bucket4j_jdk17-lettuce:8.23.0` in `pom.xml`, and `spring.data.redis` in `application.yaml`.
  - Created `RedisConfig.java` (`@EnableCaching`, 60s JSON `RedisCacheConfiguration`, explicit `RedisCacheManager`, Lettuce `ProxyManager<String>` with TTL).
  - Upgraded `RateLimitService.java` to Redis `ProxyManager`, added `@Jacksonized` on `StorageStatsResponse`, `@Cacheable("systemStats", sync = true)` on `AdminService`, and `@CacheEvict` on `FileService` & `AdminService`.

### 💡 Idea #18: Transactional Email Service (SMTP / Mailhog / AWS SES)
- **The Feature**: Send asynchronous emails (via `@Async` + **Mailpit/Mailhog** in Docker for local testing) for email verification on signup, forgot/reset password links, quota 90% warnings, and *"Alice shared a file with you"* notifications.
- **What It Teaches**: Time-limited single-use verification tokens, async email queuing, Docker local mail testing.

---

## Tier 4: Production DevOps, Observability & Testing

### 💡 Idea #19: Full Observability Stack (OpenTelemetry + Prometheus + Grafana + Loki)
- **The Feature**: Upgrade basic `/actuator/health` into full **Three-Pillar Observability**:
  - **Metrics**: Prometheus scraping Micrometer counters (upload success/fail rate, CAS deduplication ratio gauge, HikariCP pool usage) visualized in Grafana dashboards.
  - **Distributed Tracing**: **OpenTelemetry** injecting `traceId` & `spanId` into every HTTP request, SQL query, and Redis call.
  - **Centralized Structured Logging**: JSON logs correlated by `traceId` in Grafana Loki.
- **What It Teaches**: How engineers debug production outages in seconds, SLIs/SLOs, Micrometer custom business metrics.

### 💡 Idea #20: Enterprise Testing Pyramid & CI/CD Deployment Pipeline
- **The Feature**:
  - **Unit Tests (JUnit 5 + Mockito)**: Fast isolated tests for `FileService`, `ShareService`, `JwtTokenProvider`, `HashUtils`.
  - **Integration Tests (MockMvc + Testcontainers)**: Spin up a **real ephemeral PostgreSQL container** in JUnit and test real SQL, Flyway migrations, HTTP status codes, and disk I/O end-to-end!
  - **CI/CD (GitHub Actions)**: Auto-run `./mvnw test`, build a lightweight **multi-stage `Dockerfile`**, scan for CVEs (Trivy), and push a deployable container image on every `git push`.
- **What It Teaches**: Testcontainers (gold standard in Java testing), multi-stage Docker builds, GitHub Actions CI/CD, 12-Factor App configuration (externalizing secrets via `.env`).

---

## Tier 5: Universal Plug-and-Play Storage Engine (Storage-as-a-Service / BaaS)

### 💡 Idea #21: Making FileVault an Embeddable Storage Plugin for *Any* External App (Like UploadThing / Cloudinary / Supabase Storage)
- **Is This Possible Without Building a Frontend?** **YES — 100%!** In fact, backend-only APIs are *how* companies like **UploadThing, Cloudinary, Filestack, and Supabase Storage** operate: external apps bring their own frontend/UI, and plug FileVault in via REST APIs, Upload Tokens, and Webhooks!

#### How External Companies Plug FileVault Into Their Stack:
```text
┌─────────────────────────────────────────────────────────────────────────┐
│     HOW AN EXTERNAL STARTUP ("Company X") PLUGS IN FILEVAULT            │
├─────────────────────────────────────────────────────────────────────────┤
│ 1. [Company X Frontend]  ──► Asks Company X Backend: "Can I upload?"    │
│                                                                         │
│ 2. [Company X Backend]   ──► Calls FileVault (`X-API-Key: fv_live_...`) │
│                              to mint a 5-min Scoped Upload Token!       │
│                                                                         │
│ 3. [Company X Frontend]  ──► Uploads file DIRECTLY to FileVault using   │
│                              that Upload Token (Company X's server      │
│                              handles zero heavy file bytes!).           │
│                                                                         │
│ 4. [FileVault Engine]    ──► Checks MIME magic bytes + scans virus +    │
│                              deduplicates via SHA-256 + stores blob.    │
│                                                                         │
│ 5. [FileVault Webhook]   ──► Sends HMAC-signed POST `file.uploaded`     │
│                              { fileId, url, size, mimeType } back to    │
│                              Company X's backend to save in their DB!   │
└─────────────────────────────────────────────────────────────────────────┘
```

#### Core Features Required to Become a Universal Plugin:
1. **Multi-App Namespace & External User Mapping**:
   - Let businesses register an `App` (`appId`, `fv_live_...` secret key) and map files to `externalUserId` (Company X's own user IDs) so their end users **never** need separate FileVault logins/passwords!
2. **Short-Lived Scoped Upload Tokens (Client-Safe Direct Uploads)**:
   - Company X's backend requests a constrained JWT Upload Token from FileVault (e.g., `maxSize=5MB`, `allowedMimeTypes=["image/png","image/jpeg"]`, `expiresIn=300s`). Company X's React/iOS/Android frontend uploads directly to FileVault using that token—safe from abuse because the rules are cryptographically signed!
3. **Per-App Policies & Dynamic CORS**:
   - Each tenant app configures its own allowed MIME whitelist, per-user quota, retention rules, custom `allowedOrigins` CORS list, and even **Bring Your Own Bucket (BYOB)** S3 credentials!
4. **Immutable CDN Delivery & `ETag` Caching**:
   - Because CAS hashes (`sha256_hash`) are immutable content fingerprints, FileVault can emit `Cache-Control: public, max-age=31536000, immutable` and `ETag: "<sha256>"` so Cloudflare / CloudFront CDNs cache files globally with zero origin hits!
5. **Auto-Generated Client SDKs via OpenAPI**:
   - Because we already generate a full OpenAPI 3 specification (`/v3/api-docs`), tools like `openapi-generator` can automatically generate plug-and-play client SDKs in **TypeScript, Python, Go, Java, and Swift** for any app to install!
- **What It Teaches**: B2B developer-platform design, capability tokens (scoped upload JWTs), webhook-driven state sync, HTTP caching (`ETag` / `immutable`), and OpenAPI-first SDK generation.

---

## Tier 6: Novel "Fix-My-Itch" Startup Differentiators (Real Unsolved Pain Points)

> 🔍 **Why This Tier Exists**: Standard file storage + auth + sharing is a strong engineering foundation, but **not yet novel**. The features below come from real, high-pain unsolved problems (like Razorpay's *Fix My Itch* philosophy) where FileVault's existing **SHA-256 CAS + Apache Tika + RBAC + Immutable Audit Logs** foundation gives you an unfair advantage!

### 💡 Idea #22: Zero-Trust AI / RAG Document Firewall (Semantic PII Pseudonymization)
- **The Real-World Itch**: Real-world data shows **22%–26% of files uploaded into company AI / RAG pipelines contain sensitive PII** (Aadhaar/PAN, SSNs, salaries, API keys, medical records). Once vectorized, that PII leaks via prompt injection. Worse, traditional "black-box redaction" breaks AI reasoning because `[REDACTED]` hides *who* owes *what* to *whom*.
- **The Novel Solution**: Build a **Semantic Pseudonymization Engine** directly inside FileVault's upload pipeline:
  1. Scan uploaded PDFs/text for PII (PAN, Aadhaar, emails, phone numbers, API keys).
  2. Replace PII with consistent, context-preserving synthetic tokens (`"Alice Sharma"` $\rightarrow$ `"Client_Alpha_1"`, `"HDFC-9921"` $\rightarrow$ `"Acct_Beta_2"`), storing the encrypted lookup vault locally.
  3. Expose a safe **"AI-Ready Stream"** endpoint (`GET /api/v1/files/{id}/ai-safe`) so LLM pipelines can reason over contracts **with zero real PII ever leaving your vault**, while authorized humans still view the original!

### 💡 Idea #23: Self-Destructing "Zero-Retention" KYC Dropzone (Fixing the WhatsApp Document Leak)
- **The Real-World Itch**: Every day, people send Aadhaar cards, PAN cards, passports, and salary slips over **WhatsApp or plain Email** to brokers, landlords, HR, and visa agents—where sensitive IDs sit forever in random phone galleries and get misused.
- **The Novel Solution**: Turn FileVault into a **1-Click Zero-Retention KYC Dropzone API**:
  - A business generates a temporary **Dropzone Upload Link** (*"Upload KYC for Acme Rental — expires in 24h, max 2 views"*).
  - Automatically strips hidden GPS/camera **EXIF metadata** from photos.
  - Dynamically stamps a diagonal **Purpose Watermark** (e.g. `"FOR ACME RENTALS KYC ONLY — 04 DEC 2026"`) onto PDFs/images before serving them.
  - Tracks exact views in `audit_logs` and **cryptographically shreds** the file once `expiresAt` or `maxViews` is reached!

### 💡 Idea #24: Cryptographic Proof-of-Integrity & Tamper-Evident Audit Chain ("Digital Notary")
- **The Real-World Itch**: Freelancers, legal firms, CA offices, and compliance teams regularly face disputes (*"Did someone alter this invoice/contract after it was uploaded?"*) or need to prove audit logs weren't silently edited in the database.
- **The Novel Solution**: Leverage FileVault's existing `sha256_hash` + `audit_logs` to build a **Verifiable Integrity Notary**:
  1. On upload, issue an HMAC-signed **Integrity Receipt** (`{ fileId, sha256Hash, actualMimeType, timestamp, signature }`).
  2. Expose **`POST /api/v1/public/verify`** — *anyone* can upload a file later and FileVault proves mathematically whether it matches the exact original byte-for-byte hash notarized at that timestamp!
  3. **Hash-Chained Audit Ledger**: Add a `previous_log_hash` and `entry_hash` column to `audit_logs` (like a mini blockchain/Merkle ledger inside PostgreSQL) so even a rogue DBA cannot alter historical audit logs undetected!

### 💡 Idea #25: Deep Polyglot Threat Firewall & PDF Sanitizer (Beyond Basic MIME Detection)
- **The Real-World Itch**: Attackers hide malicious JavaScript inside valid PDFs or embed PHP/executable payloads inside valid JPEG headers (**polyglot files**) that pass basic magic-byte checks.
- **The Novel Solution**: Upgrade `MimeTypeDetector` into a **Content Disarm & Reconstruction (CDR)** pipeline:
  - Detect and reject PDFs containing `/JavaScript`, `/Launch`, or `/EmbeddedFile` actions.
  - Re-encode untrusted uploaded images/PDFs to strip hidden steganography/polyglot payloads safely before storage.

### 💡 Idea #26: One-Click Compliance Pack Exporter (SOC2 / HIPAA / DPDP Act)
- **The Real-World Itch**: Startups fail enterprise security reviews because they cannot cleanly prove *who accessed what, when access was revoked, and whether deleted PII was truly purged from disk*.
- **The Novel Solution**: Add **`GET /api/v1/admin/compliance-pack`** to generate a signed JSON/CSV bundle combining hash-chained `audit_logs`, `FileShare` permission history, and physical CAS shred confirmations (`reference_count == 0` deletion proofs) for instant auditor sign-off!

---

## Tier 7: Core Backend Engineering Gaps (Caching, HTTP & Concurrency)

### 💡 Idea #27: HTTP Conditional Caching (`ETag` + `304 Not Modified` + Immutable CDN Cache)
- **The Feature**: On `GET /api/v1/shares/public/{fileId}/download`, emit `ETag: "<sha256_hash>"` and `Cache-Control: public, max-age=31536000, immutable`. If the client sends `If-None-Match: "<sha256_hash>"`, short-circuit with **`304 Not Modified`** and zero disk/network transfer!
- **What It Teaches**: Browser/CDN conditional caching (`ETag` vs `Last-Modified`), why CAS hashes make `immutable` caching 100% safe without stale-cache bugs.

### [x] 💡 Idea #28: CAS Upload Concurrency Race Protection & `Idempotency-Key` Support *(Completed 2026-12-19)*
- **Completed**:
  - Atomic PostgreSQL `INSERT ... ON CONFLICT (sha256_hash) DO UPDATE ... RETURNING reference_count` (`FileContentRepository.upsertAndReturnRefCount`).
  - Pessimistic write row lock (`@Lock(LockModeType.PESSIMISTIC_WRITE)`) on `FileContent` during `deleteFile(...)`.
  - Flyway `V3__add_idempotency_keys.sql`, `IdempotencyKey` entity/repository, and optional `Idempotency-Key` header in `FileController` / `FileService`.




