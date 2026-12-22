# Backend Architecture Map & Study Guide: Secure File Vault

> **Goal**: Master the core backend mechanisms of Secure File Vault from real source code, understand failure boundaries and trade-offs, and back up every SDE-1 resume bullet in interviews.
> **Target Level**: Junior / SDE-1 Java & Spring Boot Engineer (`Java 27`, `Spring Boot 4.1.2`, `PostgreSQL 16`).
> **Scope**: `guide-backend` — `filevault/` (54 Java files + Flyway `V1__initial_schema.sql` + `application.yaml`). *Note: No frontend exists in this repository; API contracts and HTTP/Swagger behavior are covered.*

---

## 1. Learning Objectives & System Map

### Problem & Engineering Goal
Secure File Vault is a multi-user file storage and sharing REST API built to solve four core backend challenges:
1. **Storage bloat from duplicate uploads** $\rightarrow$ Decouple logical user metadata (`user_files`) from physical blobs (`file_contents`) using **SHA-256 Content-Addressable Storage (CAS)** and reference counting.
2. **File-extension spoofing** $\rightarrow$ Inspect leading magic bytes with **Apache Tika** (`MimeTypeDetector`) rather than trusting filename extensions or `Content-Type` headers.
3. **API abuse & unauthorized access** $\rightarrow$ Enforce **stateless HMAC-signed JWT** authentication, **RBAC / ownership / share permissions**, and **Bucket4j token-bucket rate limiting** in the servlet filter chain.
4. **Compliance traceability** $\rightarrow$ Provide a dedicated `audit_logs` entity/service (`AuditService`) and admin analytics (`AdminController`).

### Module Responsibilities

| Module / Package | Core Responsibility | Key Classes |
| :--- | :--- | :--- |
| `config` | Security filter chain, CORS, OpenAPI 3, typed `filevault.*` properties | `SecurityConfig`, `StorageProperties`, `OpenApiConfig` |
| `security` | Stateless JWT parsing, validation, and `UserDetails` loading | `JwtAuthenticationFilter`, `JwtTokenProvider`, `CustomUserDetailsService` |
| `ratelimit` | Per-user / per-IP token-bucket throttling (`429 Too Many Requests`) | `RateLimitFilter`, `RateLimitService` |
| `common` | Standard `ApiResponse`/`ErrorResponse` envelopes, `@RestControllerAdvice`, SHA-256 & Tika helpers | `GlobalExceptionHandler`, `HashUtils`, `MimeTypeDetector` |
| `modules.auth` / `user` | Registration, BCrypt login, quota tracking, storage stats | `AuthController`, `AuthService`, `User`, `Role` |
| `modules.file` | Multipart upload, CAS dedup, sharded disk storage, dynamic search (`Specification`), folders, safe delete | `FileController`, `FileService`, `LocalStorageServiceImpl`, `UserFileSpecification` |
| `modules.share` | Explicit user shares (`READ` vs `DOWNLOAD`), visibility (`PRIVATE`/`SHARED`/`PUBLIC`), public downloads | `ShareController`, `ShareService`, `FileShare` |
| `modules.admin` / `audit` | `ROLE_ADMIN` global stats/moderation and `audit_logs` persistence/queries | `AdminController`, `AdminService`, `AuditService`, `AuditLog` |

### End-to-End Request Flows

1. **Protected Upload Flow (`POST /api/v1/files/upload`)**:
   `HTTP Request` $\rightarrow$ `JwtAuthenticationFilter` (sets `SecurityContext`) $\rightarrow$ `RateLimitFilter` (consumes `user:<name>` token) $\rightarrow$ `FileController.uploadFile` $\rightarrow$ `FileService.uploadFile` (quota check $\rightarrow$ Tika magic bytes $\rightarrow$ SHA-256 digest $\rightarrow$ `file_contents` hit/miss $\rightarrow$ `LocalStorageServiceImpl.store` on miss $\rightarrow$ `user_files` insert + quota debit) $\rightarrow$ `201 Created`.
2. **Safe CAS Deletion Flow (`DELETE /api/v1/files/{id}`)**:
   `FileService.deleteFile` $\rightarrow$ delete `user_files` row + `flush()` (required by `ON DELETE RESTRICT`) $\rightarrow$ refund `users.used_storage_bytes` $\rightarrow$ decrement `file_contents.reference_count` $\rightarrow$ delete `file_contents` row + disk blob **only if `reference_count == 0`**.
3. **Shared Download Flow (`GET /api/v1/shares/{fileId}/download`)**:
   `ShareService.downloadSharedFile` $\rightarrow$ allow if `isOwner` or `PUBLIC` $\rightarrow$ else require `file_shares` row with `SharePermission.DOWNLOAD` (`READ` gets `403`) $\rightarrow$ increment `download_count` $\rightarrow$ stream `Resource` with `Content-Disposition: attachment`.

---

## 2. Core Learning Roadmap

| Course ID | Topic, Lesson & Interactive Visual | Prerequisites | What You Must Master | Maps To |
| :--- | :--- | :--- | :--- | :--- |
| **C01** | [CAS Deduplication & Safe Garbage Collection](../guide-backend/C01-cas-deduplication.md) \| [Interactive HTML: CAS Dedup & RefCount](../guide-backend/topics/C01-cas-deduplication.html) | None | Two-table CAS schema (`file_contents` vs `user_files`), 2-level sharded paths, `ON DELETE RESTRICT` + `flush()`, race conditions under concurrent uploads | **B1, Q1, Q2** |
| **C02** | [Apache Tika Magic-Byte Validation & Stream Rewind](../guide-backend/C02-tika-mime-validation.md) | C01 | Why extensions lie, `BufferedInputStream.mark/reset` (`8192` bytes), `detectMimeType` vs `isMimeTypeConsistent` | **B2, Q3** |
| **C03** | [Bucket4j Token-Bucket Rate Limiting Filter](../guide-backend/C03-bucket4j-rate-limiting.md) \| [Interactive HTML: Filter Chain & Token Bucket](../guide-backend/topics/C03-bucket4j-rate-limiting.html) | None | Filter order (`JwtAuthenticationFilter` before `RateLimitFilter`), `user:` vs `ip:` keying, `shouldNotFilter`, `429` + `Retry-After`, in-memory `ConcurrentHashMap` limit | **B3, Q4** |
| **C04** | [Stateless JWT Auth, RBAC & Share Access Control](../guide-backend/C04-stateless-jwt-rbac.md) \| [Interactive HTML: Security & Share Gate](../guide-backend/topics/C04-stateless-jwt-rbac.html) | C03 | `SessionCreationPolicy.STATELESS`, `OncePerRequestFilter`, `ROLE_ADMIN` matcher, `READ` vs `DOWNLOAD` vs `PUBLIC` checks | **B4, Q5, Q6** |
| **C05** | [Dynamic Search (`Specification`), Flyway & Async Audit Trail](../guide-backend/C05-async-audit-and-search.md) | C01, C04 | Flyway vs Hibernate DDL, `CriteriaBuilder` dynamic `WHERE` predicates, `@Async` audit architecture & current `@EnableAsync` wiring gap | **B5, Q7** |
| **C06** | [View-Only Multi-Media Content Previewer](../guide-backend/C06-inline-media-previewer.md) | C04 | `Content-Disposition: inline`, `ResourceRegion` HTTP `206`, SVG/HTML XSS blocklist, `nosniff`, `no-store`, `fetch()` + `Blob` URL viewer | **B6, Q8–Q11** |
| **C07** | [Expiring Share Links & Live `@EnableAsync` Audit Trail](../guide-backend/C07-expiring-shares-and-async-audit.md) | C04, C05 | Flyway `V2` + partial index, `@Future`, `410 Gone`, `@EnableAsync` AOP proxy, `readOnly = true` vs `INSERT`, `/admin/audit-logs` | **B7, Q12–Q13** |
| **C08** | [CAS Concurrency Race Protection & `Idempotency-Key`](../guide-backend/C08-cas-concurrency-and-idempotency.md) | C01 | PostgreSQL `ON CONFLICT DO UPDATE` vs `synchronized`, `PESSIMISTIC_WRITE` (`FOR UPDATE`), `V3` `Idempotency-Key` | **B8, Q14–Q16** |
| **C09** | [Redis Distributed Caching & Rate Limiting](../guide-backend/C09-redis-caching-and-rate-limiting.md) | C03 | `@Cacheable(sync=true)`, `@CacheEvict`, `RedisCacheManager`, `@Jacksonized`, `LettuceBasedProxyManager` + TTL | **B9, Q17–Q19** |

---

## 3. Prerequisites (Quick Refreshers)

| Concept | Why It Blocks Understanding | Where It Appears |
| :--- | :--- | :--- |
| **Servlet `FilterChain` & `OncePerRequestFilter`** | Rate limiting and JWT validation happen *before* Spring MVC controllers ever run. | `SecurityConfig.java`, `JwtAuthenticationFilter.java`, `RateLimitFilter.java` |
| **JPA Persistence Context & `flush()`** | Deleting a child row (`user_files`) before parent (`file_contents`) requires `flush()` to satisfy `ON DELETE RESTRICT`. | `FileService.java` (`deleteFile`) |
| **HTTP Headers (`Authorization`, `Content-Disposition`, `Retry-After`)** | Controls Bearer auth, download vs inline browser behavior, and `429` backoff. | `ShareController.java`, `RateLimitFilter.java` |

---

## 4. Resume-to-Interview Navigation

| Pillar ID | Architecture Pillar | Core Lesson | Interview Questions |
| :--- | :--- | :--- | :--- |
| **B1** | Content-Addressable Storage (CAS) Deduplication | [C01](../guide-backend/C01-cas-deduplication.md) | [Q1, Q2](./interview-qa.md#q1-why-separate-user_files-and-file_contents-in-cas) |
| **B2** | Magic-Byte MIME Inspection & Streaming Validation | [C02](../guide-backend/C02-tika-mime-validation.md) | [Q3](./interview-qa.md#q3-how-does-apache-tika-inspect-streams-without-breaking-sha-256-hashing) |
| **B3** | Per-Identity Token-Bucket Rate Limiting | [C03](../guide-backend/C03-bucket4j-rate-limiting.md) | [Q4](./interview-qa.md#q4-why-place-ratelimitfilter-after-jwtauthenticationfilter) |
| **B4** | Stateless JWT Security & Granular File Sharing | [C04](../guide-backend/C04-stateless-jwt-rbac.md) | [Q5, Q6](./interview-qa.md#q5-how-does-stateless-jwt-rbac-work-in-securityconfig) |
| **B5** | Dynamic Criteria Search & Async Audit Architecture | [C05](../guide-backend/C05-async-audit-and-search.md) | [Q7](./interview-qa.md#q7-how-do-dynamic-search-and-async-audit-logging-work) |
| **B6** | View-Only Multi-Media Content Previewer | [C06](../guide-backend/C06-inline-media-previewer.md) | [Q8–Q11](./interview-qa.md#q8-why-resourceregion-and-http-206-partial-content-instead-of-byte-or-base64-json) |
| **B7** | Expiring Share Links & Live Async Audit | [C07](../guide-backend/C07-expiring-shares-and-async-audit.md) | [Q12–Q13](./interview-qa.md#q12-why-add-v2__add_share_expiry-with-a-partial-index-and-return-410-gone) |
| **B8** | CAS Concurrency & Idempotency-Key | [C08](../guide-backend/C08-cas-concurrency-and-idempotency.md) | [Q14–Q16](./interview-qa.md#q14-why-use-postgresql-insert--on-conflict-do-update-instead-of-java-synchronized) |
| **B9** | Redis Caching & Rate Limiting | [C09](../guide-backend/C09-redis-caching-and-rate-limiting.md) | [Q17–Q19](./interview-qa.md#q17-why-move-bucket4j-from-concurrenthashmap-to-redis-lettucebasedproxymanager) |

---

## 5. Future Roadmap (Not Yet Implemented — Keep Separate!)

All items in [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md) (Tiers 1–6) are **planned enhancements**, **not** current capabilities:
- **Near-Term**: HTTP `ETag` conditional caching (`IDEA #27`), Automated tests & CI/CD (`IDEA #20`). *(Completed: `IDEA #1` [C06], `IDEA #12` [C07], `IDEA #28` [C08], `IDEA #17` [C09].)*
- **Cloud & SaaS**: S3/MinIO + Presigned URLs (`IDEA #3`), Redis distributed rate limiting (`IDEA #17`), Embeddable Storage BaaS Plugin (`IDEA #21`).
- **Novel Differentiators**: AI/RAG PII Pseudonymization (`IDEA #22`), Zero-Retention KYC Dropzone (`IDEA #23`), Digital Notary & Hash-Chained Audit Ledger (`IDEA #24`).

---

## 6. High-Yield Memory Outline (Before Any Interview)

1. **Always explain the 2-table CAS split first**: `file_contents` owns physical bytes + `sha256_hash` + `reference_count`; `user_files` owns per-user `filename`, `folder_id`, `visibility`, and quota accounting.
2. **Know the filter chain order**: `JwtAuthenticationFilter` runs **before** `RateLimitFilter` so authenticated requests are throttled by `user:<username>` instead of shared NAT IPs.
3. **Know what scales horizontally vs. what's still single-node**: Rate limiting (Bucket4j Redis), metadata caching (Redis `@Cacheable`), and CAS dedup/delete (`ON CONFLICT DO UPDATE`, `PESSIMISTIC_WRITE`) are now multi-node safe! Physical blob storage (`./storage` local disk) still needs S3/MinIO (`IDEA #3`) for multi-instance deployment.
4. **Know the exact current audit & MIME boundaries**: `@EnableAsync` and `ShareService`/`FileService` audit logging are now live; `MimeTypeDetector.isMimeTypeConsistent` is defined for optional strict mismatch rejection on upload.
