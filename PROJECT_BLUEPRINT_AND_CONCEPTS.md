# Secure File Vault — Architecture Blueprint & Evolution Plan

> 📌 **Role of This Document**: High-level system architecture, database mental model, and target evolution blueprint from the **Implemented Core (Java 27 + Spring Boot 4 + PostgreSQL 16)** to the **Startup & BaaS Platform Roadmap** tracked in [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md).

---

## Part 1: Implemented Core Architecture (Live Today)

### 1. Content-Addressable Storage (CAS) & Deduplication
Logical user files (`user_files`) are decoupled from physical storage blobs (`file_contents`):

```text
[ User Upload: report.pdf ]
         │
         ▼
1. Apache Tika Magic-Byte Inspection (rejects spoofed extensions/MIME types)
         │
         ▼
2. Streaming SHA-256 Digest + Quota Check
         │
         ▼
Does `sha256_hash` already exist in `file_contents`?
   ├── YES (Cache Hit):
   │     1. Increment `file_contents.reference_count` by 1.
   │     2. Skip writing duplicate bytes to disk.
   │     3. Create a new `user_files` metadata row pointing to existing `content_id`.
   └── NO (New Blob):
         1. Store bytes under sharded CAS path (`./storage/{h[0..1]}/{h[2..3]}/{sha256}`).
         2. Insert `file_contents` row (`reference_count = 1`).
         3. Insert `user_files` metadata row pointing to new `content_id`.
```

### 2. Core Relational Schema (`V1__initial_schema.sql`)
- **`users`**: Authentication (`BCrypt`), RBAC (`ROLE_USER`, `ROLE_ADMIN`), and `storage_quota_bytes`.
- **`file_contents`** *(Physical Layer)*: `sha256_hash` (UNIQUE, indexed), `file_size_bytes`, `storage_path`, `reference_count`.
- **`user_files`** *(Logical Layer)*: `user_id`, `content_id`, `folder_id`, `filename`, `declared_mime_type`, `actual_mime_type`, `visibility` (`PRIVATE`, `SHARED`, `PUBLIC`), `download_count`.
- **`folders`**: Hierarchical per-user folder organization.
- **`file_shares`**: Granular user-to-user access (`READ`, `DOWNLOAD`, etc.).
- **`audit_logs`**: Non-blocking `@Async` security & activity trail.

### 3. Request Security Pipeline
```text
HTTP Request ──► RateLimitFilter (Bucket4j Token Bucket -> 429)
             ──► JwtAuthenticationFilter (Stateless HMAC JWT)
             ──► SecurityFilterChain (RBAC & Ownership Checks)
             ──► Spring MVC Controller -> Transactional Service -> PostgreSQL / Disk
             ──► @Async AuditService (Async Thread Pool -> audit_logs)
```

---

## Part 2: Core Backend Concepts Mastered

| Area | Pattern / Technology | Engineering Principle |
| :--- | :--- | :--- |
| **Schema Evolution** | Flyway DDL + Hibernate JPA DML | Versioned, repeatable SQL migrations without `ddl-auto=update` risks. |
| **Deduplication** | SHA-256 CAS + `reference_count` | Halves disk usage; physical bytes deleted only when `reference_count == 0`. |
| **Upload Security** | Apache Tika Magic Bytes | Never trust file extensions or HTTP `Content-Type` headers. |
| **Rate Limiting** | Bucket4j Token Bucket Filter | Protects API before Spring MVC dispatch (`429 Too Many Requests`). |
| **Dynamic Search** | JPA `Specification<UserFile>` | Type-safe composable SQL `WHERE` predicates + pagination. |
| **Observability** | `@Async` Audit + OpenAPI 3 | Decouples compliance logging from API latency; live Swagger docs. |

---

## Part 3: Target Future Architecture (From `IDEA.md` Tiers 1–6)

As we implement features from [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md), the single-node monolith evolves into a **multi-tenant, pluggable Storage-as-a-Service & Security/Compliance platform**:

```text
  [ Client Apps / Web / Mobile / AI RAG Pipelines / Tenant Backends ]
                                │
             (JWT / Scoped Upload Token / Tenant API Key)
                                ▼
  ┌─────────────────────────────────────────────────────────────────┐
  │                 FILEVAULT API GATEWAY & SECURITY                │
  │  • Distributed Rate Limiting (Bucket4j + Redis)                 │
  │  • Scoped JWT Upload Tokens + Tenant CORS + RBAC                │
  │  • Content Previewer (Inline Watermarked Stream, No Download)   │
  └───────────────┬─────────────────────────────────┬───────────────┘
                  │                                 │
                  ▼                                 ▼
  ┌───────────────────────────────┐ ┌───────────────────────────────┐
  │   STORAGE & CAS ENGINE        │ │   NOVEL "FIX-MY-ITCH" LAYER   │
  │ • S3 / MinIO + Presigned URLs │ │ • AI/RAG PII Pseudonymizer    │
  │ • Chunked Upload Dedup        │ │ • Zero-Retention KYC Dropzone │
  │ • File Versioning & Trash GC  │ │ • Digital Notary & Hash-Chain │
  │ • Per-Tenant Envelope KMS     │ │ • Polyglot/PDF CDR Sanitizer  │
  │ • Immutable CDN / ETag Cache  │ │ • SOC2/HIPAA Compliance Pack  │
  └───────────────┬───────────────┘ └───────────────┬───────────────┘
                  │                                 │
                  ▼                                 ▼
  ┌─────────────────────────────────────────────────────────────────┐
  │                ASYNC WORKERS & EVENT STREAM                     │
  │  • ClamAV Malware Scan  • EXIF Strip & Watermark  • Webhooks    │
  │  • Hash-Chained Audit Ledger  • Usage Metering / Stripe Billing │
  └─────────────────────────────────────────────────────────────────┘
```

### Evolution Phases (Tracked in [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md))
1. **Tier 1 (Immediate Product & Scale Polish)**: Read-Only Content Previewer (`#1`), 1M-user load & index tuning (`#2`).
2. **Tier 2 (Cloud-Native Storage)**: S3/MinIO + Presigned URLs (`#3`), Chunked Dedup (`#4`), Versioning (`#5`), Soft-Delete Trash GC (`#6`), Async Workers (`#7`), Envelope KMS Encryption (`#8`), ClamAV (`#9`).
3. **Tier 3 (Enterprise Security & Sharing)**: Refresh Tokens / MFA / OAuth2 (`#10`), Scoped API Keys (`#11`), Expiring Share Links + Audit Wiring (`#12`), Full-Text Search & Tags (`#13`).
4. **Tier 4 (Multi-Tenant SaaS & BaaS Plugin)**: Organizations & Quotas (`#14`), Stripe Metering (`#15`), Signed Webhooks (`#16`), Redis Distributed Rate Limiting (`#17`), Email Notifications (`#18`), OpenTelemetry (`#19`), Testcontainers CI/CD (`#20`), Universal Embeddable Storage BaaS Plugin (`#21`).
5. **Tier 6 (Novel Startup Differentiators)**: Zero-Trust AI/RAG PII Firewall (`#22`), Self-Destructing KYC Dropzone (`#23`), Cryptographic Digital Notary (`#24`), Deep Polyglot/PDF CDR Sanitizer (`#25`), One-Click Compliance Pack Exporter (`#26`).
