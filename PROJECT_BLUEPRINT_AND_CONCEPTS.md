# Secure File Vault Backend: Blueprint, Concepts & Project Plan

This document is your master blueprint for building the **Secure File Vault** backend in **Java (Spring Boot 3 + PostgreSQL)**. It contains the engineering concepts, database design, feature-by-feature mechanics, and a file tree tracker with checkboxes `[ ]` / `[x]` that we will update after completing each file.

---

## Part 1: Core System Architecture & Mental Model

### The Separation of Metadata and Content Addressable Storage (CAS)
In typical naive applications, uploading a file means saving `file.txt` to a folder and storing the path in a table. In a **deduplication vault**, this model is completely redesigned into two distinct layers:

```
[ User Upload: report.pdf ] 
         │
         ▼
Calculate SHA-256 Checksum (e.g., e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855)
         │
         ▼
Does Content Hash already exist in `file_contents`?
   ├── YES: 
   │     1. Increment `file_contents.reference_count` by 1.
   │     2. Do NOT write duplicate file to disk/S3.
   │     3. Create new `user_files` metadata entry pointing to existing content ID.
   │     4. Record deduplication savings for the user!
   └── NO: 
         1. Store file bytes to disk using its hash as the filename (`/storage/{hash}`).
         2. Insert row into `file_contents` with `reference_count = 1`.
         3. Create new `user_files` metadata entry pointing to new content ID.
```

### Relational Schema Design
1. **`users`**: Manages authentication, roles (`ROLE_USER`, `ROLE_ADMIN`), and storage quota limit (`storage_quota_bytes`).
2. **`file_contents`** (Physical Layer): 
   - `id` (UUID), `sha256_hash` (VARCHAR 64, UNIQUE, Indexed), `file_size_bytes` (BIGINT), `storage_path` (VARCHAR), `reference_count` (INT).
3. **`user_files`** (Logical Layer):
   - `id` (UUID), `user_id` (FK to users), `content_id` (FK to file_contents), `filename` (VARCHAR), `declared_mime_type` (VARCHAR), `actual_mime_type` (VARCHAR), `file_size_bytes` (BIGINT), `folder_id` (optional FK), `visibility` (ENUM: `PRIVATE`, `PUBLIC`, `SHARED`), `download_count` (BIGINT), `created_at`, `updated_at`.
4. **`file_shares`**:
   - `id` (UUID), `file_id` (FK to user_files), `shared_with_user_id` (FK to users), `permission` (READ, DOWNLOAD), `created_at`.
5. **`file_tags`**:
   - `file_id` (FK to user_files), `tag_name` (VARCHAR, Indexed).
6. **`audit_logs`**:
   - `id` (UUID), `user_id`, `action` (UPLOAD, DOWNLOAD, DELETE, SHARE), `file_id`, `ip_address`, `timestamp`.

---

## Part 2: Backend Concepts You Will Learn & Master

> 💡 *Note: This section lists the core architectural concepts and brief summaries. For comprehensive deep-dives, line-by-line file explanations, and real-world analogies, refer to [NOTES.md](file:///home/rzn/Projects/filevault_java/NOTES.md).*

| Feature Area | Backend Concept & Design Pattern | Production Principle Learned |
| :--- | :--- | :--- |
| **Database Migrations vs JPA** | **Flyway Schema Evolution (DDL) + JPA ORM (DML)** | Version-controlled, immutable database schema transitions; preventing silent data loss caused by ORM auto-generation. |
| **Deduplication** | **Content-Addressable Storage (CAS)** & **Reference Counting** | Saving disk I/O, reducing storage costs, idempotent uploads. |
| **File Deletion** | **Garbage Collection Pattern** & **Two-Phase Removal** | Never physically delete a blob while other users still reference it (`ref_count > 1`). Only remove disk bytes when `ref_count == 0`. |
| **MIME Validation** | **Magic Byte Inspection** (via Apache Tika) | Preventing malicious file uploads (e.g. executable disguised as a PDF or image). File extensions cannot be trusted. |
| **Rate Limiting** | **Token Bucket Algorithm** (Bucket4j) | Protecting backend APIs from DDoS and brute force. Returning standard `429 Too Many Requests` with retry headers. |
| **Storage Quotas** | **Atomic Checks & Pre-allocation Transactions** | Checking user usage + new file size <= quota limit *before* saving bytes. Handling concurrency race conditions. |
| **Search & Filtering** | **Dynamic JPA Specification & Composite Indexing** | Combining arbitrary query params (name, mime, date, tag, size) without writing messy static SQL or brittle concatenations. |
| **Security & RBAC** | **Stateless JWT + Spring Security 6 SecurityFilterChain** | Method-level security (`@PreAuthorize("hasRole('ADMIN')")`), uploader ownership verification (`isOwner`), public link tokens. |
| **Audit Logging** | **Spring AOP (Aspect-Oriented Programming)** or Event Listeners | Decoupling business logic from compliance tracking. Non-blocking logging of all file actions. |
| **API Contract** | **OpenAPI 3 / Swagger Specifications** | Self-documenting REST APIs with models, examples, and status code descriptions. |

---

## Part 3: Project Tree & Completion Tracker

We will track every file we build. A checkmark `[x]` will be placed once you review and integrate the file.

```text
filevault-backend/
├── pom.xml                                               # [x] Step 1: Project dependencies & build configuration
├── docker-compose.yml                                    # [x] Step 2: PostgreSQL local dev environment
├── src/
│   ├── main/
│   │   ├── resources/
│   │   │   ├── application.yml                           # [x] Step 3: Application configurations & profiles
│   │   │   └── db/migration/
│   │   │       └── V1__initial_schema.sql                # [ ] Step 4: Flyway database schema & indexes
│   │   └── java/com/balkanid/filevault/
│   │       ├── FileVaultApplication.java                 # [ ] Step 5: Spring Boot Entrypoint
│   │       ├── common/
│   │       │   ├── dto/
│   │       │   │   ├── ApiResponse.java                  # [ ] Step 6: Generic API response wrapper
│   │       │   │   └── ErrorResponse.java                # [ ] Step 7: Structured error response model
│   │       │   ├── exception/
│   │       │   │   ├── AppException.java                 # [ ] Step 8: Base runtime business exception
│   │       │   │   ├── ResourceNotFoundException.java    # [ ] Step 9: 404 handler
│   │       │   │   ├── StorageQuotaExceededException.java# [ ] Step 10: Quota exceeded exception
│   │       │   │   ├── InvalidFileException.java         # [ ] Step 11: MIME mismatch / corrupted file
│   │       │   │   ├── RateLimitExceededException.java   # [ ] Step 12: 429 Rate limit exception
│   │       │   │   └── GlobalExceptionHandler.java       # [ ] Step 13: Centralized @RestControllerAdvice
│   │       │   └── util/
│   │       │       ├── HashUtils.java                    # [ ] Step 14: Streaming SHA-256 calculation
│   │       │       └── MimeTypeDetector.java             # [ ] Step 15: Magic byte validator via Apache Tika
│   │       ├── config/
│   │       │   ├── OpenApiConfig.java                    # [ ] Step 16: Swagger / OpenAPI specification
│   │       │   └── StorageProperties.java                # [ ] Step 17: Type-safe configuration for storage & quotas
│   │       ├── security/
│   │       │   ├── JwtTokenProvider.java                 # [ ] Step 18: JWT generation, validation & claims
│   │       │   ├── JwtAuthenticationFilter.java          # [ ] Step 19: Bearer token extraction filter
│   │       │   ├── CustomUserDetailsService.java         # [ ] Step 20: Spring Security UserDetails adapter
│   │       │   └── SecurityConfig.java                   # [ ] Step 21: SecurityFilterChain, CORS & password encoder
│   │       ├── ratelimit/
│   │       │   ├── RateLimitService.java                 # [ ] Step 22: Bucket4j token bucket manager
│   │       │   └── RateLimitFilter.java                  # [ ] Step 23: Per-user rate limiting HTTP filter
│   │       ├── modules/
│   │       │   ├── user/
│   │       │   │   ├── entity/
│   │       │   │   │   ├── Role.java                     # [ ] Step 24: Role enum (ROLE_USER, ROLE_ADMIN)
│   │       │   │   │   └── User.java                     # [ ] Step 25: User JPA Entity
│   │       │   │   ├── repository/
│   │       │   │   │   └── UserRepository.java           # [ ] Step 26: User database queries
│   │       │   │   └── dto/
│   │       │   │       ├── UserProfileResponse.java      # [ ] Step 27: User info and quota DTO
│   │       │   │       └── StorageStatsResponse.java     # [ ] Step 28: Deduplication savings statistics DTO
│   │       │   ├── auth/
│   │       │   │   ├── dto/
│   │       │   │   │   ├── RegisterRequest.java          # [ ] Step 29: Registration validation DTO
│   │       │   │   │   ├── LoginRequest.java             # [ ] Step 30: Login credentials DTO
│   │       │   │   │   └── AuthResponse.java             # [ ] Step 31: JWT auth token response DTO
│   │       │   │   ├── service/
│   │       │   │   │   └── AuthService.java              # [ ] Step 32: Authentication business logic
│   │       │   │   └── controller/
│   │       │   │       └── AuthController.java           # [ ] Step 33: Auth REST endpoints (/api/v1/auth)
│   │       │   ├── file/
│   │       │   │   ├── entity/
│   │       │   │   │   ├── FileContent.java              # [ ] Step 34: Physical file content entity (CAS)
│   │       │   │   │   ├── UserFile.java                 # [ ] Step 35: Logical file metadata entity
│   │       │   │   │   ├── FileVisibility.java           # [ ] Step 36: Visibility enum (PRIVATE, PUBLIC, SHARED)
│   │       │   │   │   └── Folder.java                   # [ ] Step 37: Folder organization entity
│   │       │   │   ├── repository/
│   │       │   │   │   ├── FileContentRepository.java    # [ ] Step 38: File content queries (by hash)
│   │       │   │   │   ├── UserFileRepository.java       # [ ] Step 39: User file queries & storage calculation
│   │       │   │   │   ├── UserFileSpecification.java    # [ ] Step 40: Dynamic JPA Criteria for filtering
│   │       │   │   │   └── FolderRepository.java         # [ ] Step 41: Folder hierarchy queries
│   │       │   │   ├── service/
│   │       │   │   │   ├── StorageService.java           # [ ] Step 42: Disk file read/write abstraction
│   │       │   │   │   ├── LocalStorageServiceImpl.java  # [ ] Step 43: Local disk storage implementation
│   │       │   │   │   └── FileService.java              # [ ] Step 44: Core vault logic (dedup, upload, delete, stats)
│   │       │   │   ├── dto/
│   │       │   │   │   ├── FileResponse.java             # [ ] Step 45: Detailed file metadata DTO
│   │       │   │   │   ├── FileSearchCriteria.java       # [ ] Step 46: Search & filter parameter DTO
│   │       │   │   │   ├── UploadResponse.java           # [ ] Step 47: Upload summary & dedup notice DTO
│   │       │   │   │   └── CreateFolderRequest.java      # [ ] Step 48: Folder creation request DTO
│   │       │   │   └── controller/
│   │       │   │       └── FileController.java           # [ ] Step 49: File management REST endpoints (/api/v1/files)
│   │       │   ├── share/
│   │       │   │   ├── entity/
│   │       │   │   │   └── FileShare.java                # [ ] Step 50: Explicit user share entity
│   │       │   │   ├── repository/
│   │       │   │   │   └── FileShareRepository.java      # [ ] Step 51: Share queries
│   │       │   │   ├── dto/
│   │       │   │   │   └── ShareRequest.java             # [ ] Step 52: Share file DTO
│   │       │   │   ├── service/
│   │       │   │   │   └── ShareService.java             # [ ] Step 53: Public/private/user sharing logic
│   │       │   │   └── controller/
│   │       │   │       └── ShareController.java          # [ ] Step 54: Sharing REST endpoints (/api/v1/shares)
│   │       │   └── admin/
│   │       │       ├── service/
│   │       │       │   └── AdminService.java             # [ ] Step 55: System-wide analytics & file oversight
│   │       │       └── controller/
│   │       │           └── AdminController.java          # [ ] Step 56: Admin REST endpoints (/api/v1/admin)
│   │       └── audit/
│   │           ├── entity/
│   │           │   └── AuditLog.java                     # [ ] Step 57: Audit event entity
│   │           ├── repository/
│   │           │   └── AuditLogRepository.java           # [ ] Step 58: Audit queries
│   │           └── service/
│   │               └── AuditService.java                 # [ ] Step 59: Asynchronous audit event recorder
```

---

## Part 4: Step-by-Step Implementation Roadmap

1. **Phase 1: Project Setup & Infrastructure** (Steps 1–4)
   - Build definition (`pom.xml`), Docker Compose for PostgreSQL, Spring Boot configuration, and Flyway schema migrations.
2. **Phase 2: Common Foundation & Error Handling** (Steps 5–15)
   - Standard response envelopes, custom business exceptions, centralized exception handler, and core utility classes (SHA-256 streaming hasher and Apache Tika MIME detector).
3. **Phase 3: Security & Rate Limiting** (Steps 16–23)
   - JWT authentication, Spring Security 6 filter chain, and Bucket4j rate limiter (2 requests/sec per user).
4. **Phase 4: User & Authentication Domain** (Steps 24–33)
   - User entity, registration, login, role management, and quota initialization.
5. **Phase 5: Core File Vault & Deduplication Engine** (Steps 34–49)
   - Content Addressable Storage (CAS), multi-file upload, MIME verification, quota enforcement, reference-counted safe deletion, dynamic search and filtering, and folders.
6. **Phase 6: Sharing, Access Control & Public Downloads** (Steps 50–54)
   - Public link downloads with atomic counter increments, private file locks, and user-to-user sharing.
7. **Phase 7: Admin Panel & Audit Logging** (Steps 55–59)
   - Global usage stats, deduplication ratio analytics, system-wide file registry, and audit logging.
