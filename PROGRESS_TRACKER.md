# Secure File Vault: Project Progress & Continuity Tracker

> ⚠️ **CRITICAL AGENT OPERATING DIRECTIVE**:
> - **DO NOT WRITE/CREATE/EDIT APPLICATION CODE FILES IN THE WORKSPACE.**
> - All application code, configuration snippets, SQL, and commands **MUST BE PROVIDED IN THE CHAT WINDOW ONLY** for manual review and insertion by the user.
> - The agent is strictly permitted to edit **ONLY** these 5 tracking/documentation files:
>   `ERROR_TRACKER.md`, `NOTES.md`, `PRODUCTION_SETUP_GUIDE.md`, `PROGRESS_TRACKER.md`, and `PROJECT_BLUEPRINT_AND_CONCEPTS.md`.
> - Do not run execution/build commands autonomously.

---

## 📌 Project Overview
- **Project Name**: Secure File Vault (Content-Addressable Storage System)
- **Stack**: Java 27 (OpenJDK), Spring Boot 4.1.2, Maven, PostgreSQL 16, Docker
- **Repository Root**: `/home/rzn/Projects/filevault_java`
- **Application Directory**: `/home/rzn/Projects/filevault_java/filevault`
- **Master Blueprint**: [PROJECT_BLUEPRINT_AND_CONCEPTS.md](file:///home/rzn/Projects/filevault_java/PROJECT_BLUEPRINT_AND_CONCEPTS.md)
- **Setup Guide**: [PRODUCTION_SETUP_GUIDE.md](file:///home/rzn/Projects/filevault_java/PRODUCTION_SETUP_GUIDE.md)

---

## 🚦 Current Status
- **Current Phase**: Phase 7 — Admin Panel & Audit Logging
- **Last Completed Step**: **Step 56: Admin REST Controller (`AdminController.java`)**
- **Next Immediate Step When Resuming**: **Step 57: Audit Event Entity (`AuditLog.java`)**

---

## 🏆 Completed Milestones & Concepts Mastered

### Phase 1: Project Setup & Infrastructure
- [x] **Step 1: Build & Dependency Management (`pom.xml`)**
  - **Date Completed**: 2026-11-02
  - **File**: `filevault/pom.xml`
  - **Dependencies Configured**:
    - `spring-boot-starter-webmvc` (REST controllers, embedded Tomcat)
    - `spring-boot-starter-data-jpa` (Hibernate ORM, transactions)
    - `spring-boot-starter-security` (SecurityFilterChain, BCrypt, Auth)
    - `spring-boot-starter-validation` (Bean validation annotations)
    - `postgresql` (JDBC Driver)
    - `spring-boot-starter-flyway` + `flyway-database-postgresql` (Schema migration engine)
    - `spring-boot-starter-actuator` (Production health & metrics)
    - `lombok` (Boilerplate reduction)
    - `org.apache.tika:tika-core` (Binary magic-byte inspection for MIME safety)
    - `com.bucket4j:bucket4j-core` (Token Bucket rate-limiting algorithm)
    - `io.jsonwebtoken:jjwt-api`, `jjwt-impl`, `jjwt-jackson` (Stateless JWT auth tokens)
    - `org.springdoc:springdoc-openapi-starter-webmvc-ui` (Swagger OpenAPI 3 interactive docs)
  - **Concept Mastered**: The role of `spring-boot-starter-parent` for dependency version alignment, and why specialized production libraries (magic-byte detection, token-bucket rate limiters) are integrated manually.
  - **Verification**: `mvn clean compile -DskipTests` -> `BUILD SUCCESS`.

- [x] **Step 2: Local Database Infrastructure (`docker-compose.yml`)**
  - **Date Completed**: 2026-11-02
  - **File**: `docker-compose.yml`
  - **Configuration**:
    - Image: `postgres:16-alpine`
    - Port mapping: `5432:5432`
    - Volume: `postgres_data` (data persistence)
    - Healthcheck: `pg_isready` interval 5s
  - **Concept Mastered**: Docker containerization for relational database persistence, zero host environment pollution, and healthcheck probing.

- [x] **Step 3: Application Configuration & Profiles (`application.yaml`)**
  - **Date Completed**: 2026-11-03
  - **File**: `filevault/src/main/resources/application.yaml`
  - **Configuration Highlights**:
    - PostgreSQL Datasource & HikariCP pool tuning (10 max, 5 idle, 300s timeout)
    - Hibernate `ddl-auto: validate` (prevents accidental schema drift/data loss)
    - `spring.jpa.open-in-view: false` (prevents DB connection leaks during HTTP request cycles)
    - Flyway migration hook enabled (`classpath:db/migration`)
    - Multipart file upload limits (50MB single file, 200MB batch)
    - Custom domain properties: 10MB quota, 2 calls/sec token bucket rate limit, 256-bit JWT signing secret
  - **Concept Mastered**: Production configuration architecture, connection pooling lifecycles, and why Open Session In View (OSIV) must be disabled.

- [x] **Step 4: Flyway Database Schema & Indexes (`V1__initial_schema.sql`)**
  - **Date Completed**: 2026-11-04
  - **File**: `filevault/src/main/resources/db/migration/V1__initial_schema.sql`
  - **Tables Created**: `users`, `folders`, `file_contents`, `user_files`, `file_shares`, `file_tags`, `audit_logs`
  - **Key Design Decisions**:
    - UUID primary keys (prevents enumeration attacks vs auto-incrementing IDs)
    - Content-Addressable Storage: `file_contents.sha256_hash` (UNIQUE) with `reference_count` for deduplication
    - `ON DELETE RESTRICT` on `user_files → file_contents` (prevents orphaned blob deletion)
    - `ON DELETE SET NULL` on `audit_logs → users` (compliance logs survive user account deletion)
    - CHECK constraints on `reference_count >= 0`, `used_storage_bytes >= 0`
  - **Concept Mastered**: Why Flyway (DDL) and JPA (DML) are used together — Flyway owns schema creation with version-controlled immutable migrations; JPA handles runtime CRUD; `ddl-auto: validate` bridges them safely.

### Phase 2: Common Foundation & Error Handling
- [x] **Step 5: Spring Boot Entrypoint (`FilevaultApplication.java`)**
  - **Date Completed**: 2026-11-04
  - **File**: `filevault/src/main/java/com/filevault/FilevaultApplication.java`
  - **Annotations Added**: `@SpringBootApplication`, `@EnableConfigurationProperties`
  - **Concept Mastered**: Beans & Dependency Injection — Spring's IoC container creates, stores, and injects objects automatically. `@SpringBootApplication` combines `@Configuration`, `@EnableAutoConfiguration`, and `@ComponentScan`. The `main()` method triggers the full Spring Boot startup lifecycle.

- [x] **Step 6: Standard API Response Envelope (`ApiResponse.java`)**
  - **Date Completed**: 2026-11-07
  - **File**: `filevault/src/main/java/com/filevault/common/dto/ApiResponse.java`
  - **Key Features**: Generic `<T>` envelope with `success`, `message`, `data` fields; Lombok `@Getter`, `@Builder`, `@AllArgsConstructor`; static factory methods `success()` and `error()`.
  - **Concept Mastered**: DTOs (Data Transfer Objects) for consistent API contracts, Java Generics for type-safe reusability, Builder pattern for readable object construction, static factory methods as a best practice from Effective Java.

- [x] **Step 7: Structured Error Response (`ErrorResponse.java`)**
  - **Date Completed**: 2026-11-07
  - **File**: `filevault/src/main/java/com/filevault/common/dto/ErrorResponse.java`
  - **Key Features**: RFC 7807-inspired structure with `status`, `error`, `message`, `path`, `timestamp`, and optional `validationErrors` map; `of()` and `ofValidation()` factory methods.
  - **Concept Mastered**: When to use ErrorResponse vs ApiResponse.error(), RFC 7807 Problem Details standard, field-level validation error maps for frontend form highlighting.

- [x] **Step 8: Base Business Exception (`AppException.java`)**
  - **Date Completed**: 2026-11-09
  - **File**: `filevault/src/main/java/com/filevault/common/exception/AppException.java`
  - **Key Features**: Extends unchecked `RuntimeException`; encapsulates `HttpStatus`; provides base structure for custom domain exceptions.
  - **Concept Mastered**: Java exception hierarchy (Checked vs Unchecked), why modern Spring Boot APIs use `RuntimeException` to avoid bloated `throws` signatures, and how a unified base exception enables centralized error handling via `@RestControllerAdvice`.

- [x] **Step 9: Resource Not Found Exception (`ResourceNotFoundException.java`)**
  - **Date Completed**: 2026-11-09
  - **File**: `filevault/src/main/java/com/filevault/common/exception/ResourceNotFoundException.java`
  - **Key Features**: Pre-configured HTTP 404 Not Found mapping; dual constructors supporting custom messages and parameterized entity lookups (`"%s not found with %s: '%s'"`).
  - **Concept Mastered**: Modern idiomatic `Optional.orElseThrow()` in Spring Data JPA; preventing NullPointerExceptions and misleading 500 errors by returning explicit 404 responses.

- [x] **Step 10: Storage Quota Exceeded Exception (`StorageQuotaExceededException.java`)**
  - **Date Completed**: 2026-11-09
  - **File**: `filevault/src/main/java/com/filevault/common/exception/StorageQuotaExceededException.java`
  - **Key Features**: Maps to HTTP 400 Bad Request; stores `quotaBytes`, `usedStorageBytes`, and `attemptedFileSizeBytes`; formats friendly diagnostic messages in Megabytes (MB).
  - **Concept Mastered**: Atomic pre-allocation checks before disk writes; understanding physical deduplication savings vs logical quota accounting.

- [x] **Step 11: Invalid File Exception (`InvalidFileException.java`)**
  - **Date Completed**: 2026-11-09
  - **File**: `filevault/src/main/java/com/filevault/common/exception/InvalidFileException.java`
  - **Key Features**: Maps to HTTP 400 Bad Request; captures `filename`, `declaredMimeType`, `actualMimeType`, and `reason`; dual constructors for MIME spoofing detection and structural file violations (0-byte/empty, path traversal).
  - **Concept Mastered**: Defense against file masquerading attacks; why client headers and extensions cannot be trusted; inspecting magic bytes via Apache Tika.

- [x] **Step 12: Rate Limit Exceeded Exception (`RateLimitExceededException.java`)**
  - **Date Completed**: 2026-11-09
  - **File**: `filevault/src/main/java/com/filevault/common/exception/RateLimitExceededException.java`
  - **Key Features**: Maps to HTTP 429 Too Many Requests (RFC 6585); records `retryAfterSeconds` wait interval for dynamic `Retry-After` HTTP header injection.
  - **Concept Mastered**: The Token Bucket rate-limiting algorithm; preventing brute force and server starvation; cooperative client retry headers.

- [x] **Step 13: Centralized Global Exception Handler (`GlobalExceptionHandler.java`)**
  - **Date Completed**: 2026-11-10
  - **File**: `filevault/src/main/java/com/filevault/common/exception/GlobalExceptionHandler.java`
  - **Key Features**: `@RestControllerAdvice` interceptor; unifies `AppException` responses with RFC 7807 problem details; adds `Retry-After` header for rate limits; formats Bean Validation field maps (`@Valid`); handles `MaxUploadSizeExceededException` (`HttpStatus.CONTENT_TOO_LARGE`); sanitizes 500 server crashes to prevent stack trace leaks.
  - **Concept Mastered**: Eliminating controller boilerplate via AOP exception translation; RFC 9110 HTTP 413 `CONTENT_TOO_LARGE` modern status code; OWASP-compliant secure error logging.

- [x] **Step 14: Streaming SHA-256 CAS Utility (`HashUtils.java`)**
  - **Date Completed**: 2026-11-11
  - **File**: `filevault/src/main/java/com/filevault/common/util/HashUtils.java`
  - **Key Features**: Streaming SHA-256 computation in 8 KB chunks; in-memory byte array hashing; 64-character hex regex validation; reflection-proof private constructor; zero-allocation hex formatting via `java.util.HexFormat`.
  - **Concept Mastered**: Content-Addressable Storage (CAS) mechanics; streaming I/O vs heap-buffering; O(1) memory overhead during large file hashing; utility class instantiation suppression.

- [x] **Step 15: Magic-Byte MIME Detector (`MimeTypeDetector.java`)**
  - **Date Completed**: 2026-11-12
  - **File**: `filevault/src/main/java/com/filevault/common/util/MimeTypeDetector.java`
  - **Key Features**: Spring `@Component` singleton wrapping Apache Tika; safe stream bookmarking via `mark(8192)` and `reset()`; MIME string normalization (stripping parameters, lowercasing) and alias compatibility matching.
  - **Concept Mastered**: True binary magic-byte inspection; stream rewinding without corrupting subsequent consumers; preventing file masquerading attacks.

- [x] **Step 16: Swagger / OpenAPI 3 Specification (`OpenApiConfig.java`)**
  - **Date Completed**: 2026-11-12
  - **File**: `filevault/src/main/java/com/filevault/config/OpenApiConfig.java`
  - **Key Features**: Spring `@Configuration` defining custom `OpenAPI` bean; metadata descriptors; global JWT Bearer security scheme definition (`SECURITY_SCHEME_NAME`).
  - **Concept Mastered**: Self-documenting API contracts; OpenAPI 3 vs Swagger UI; interactive testing in browser; JWT authentication integration with Swagger's 🔒 Authorize dialog.

- [x] **Step 17: Type-Safe Storage & Domain Properties (`StorageProperties.java`)**
  - **Date Completed**: 2026-11-14
  - **File**: `filevault/src/main/java/com/filevault/config/StorageProperties.java`
  - **Key Features**: `@ConfigurationProperties(prefix = "filevault")` binding; nested configuration static classes for `Storage` (uploadDir), `Quota` (10 MB default limit), `RateLimit` (2 req/sec), and `Jwt` (secret & expiration); eliminates magic strings and resolves IDE property warnings.
  - **Concept Mastered**: Type-safe configuration binding vs loose `@Value` annotations; encapsulation via nested classes; relaxed binding from YAML to camelCase fields.

- [x] **Step 18: JWT Token Provider Utility (`JwtTokenProvider.java`)**
  - **Date Completed**: 2026-11-17
  - **File**: `filevault/src/main/java/com/filevault/security/JwtTokenProvider.java`
  - **Key Features**: Modern JJWT 0.12 API; HMAC-SHA256 signing with 256-bit secret key; constructor injection from `StorageProperties`; token creation with subject and role claims; safe claim parsing and validation with granular exception catching (`ExpiredJwtException`, `MalformedJwtException`, `SecurityException`).
  - **Concept Mastered**: Stateless authentication with digital passport tokens; HMAC cryptographic signatures preventing payload tampering; difference between raw secret string and `SecretKey` cryptographic object.

- [x] **Step 19: JWT Authentication Filter (`JwtAuthenticationFilter.java`)**
  - **Date Completed**: 2026-11-17
  - **File**: `filevault/src/main/java/com/filevault/security/JwtAuthenticationFilter.java`
  - **Key Features**: Extends `OncePerRequestFilter` for guaranteed single execution per dispatch; extracts RFC 6750 `Authorization: Bearer <token>` header; validates cryptographic signature and expiration via `JwtTokenProvider`; queries `UserDetailsService` to build `UsernamePasswordAuthenticationToken` with authorities; stamps authentication into Spring's `SecurityContextHolder` (`ThreadLocal`); safely propagates request along `FilterChain`.
  - **Concept Mastered**: The Servlet Filter Chain architecture; `OncePerRequestFilter` vs standard Servlet `Filter`; `SecurityContextHolder` and `ThreadLocal` context binding; how stateless REST APIs re-authenticate requests per dispatch without server-side HTTP session overhead.

- [x] **Step 20: Custom User Details Service (`CustomUserDetailsService.java`)**
  - **Date Completed**: 2026-11-17
  - **File**: `filevault/src/main/java/com/filevault/security/CustomUserDetailsService.java`
  - **Key Features**: Spring `@Service` implementing `UserDetailsService`; provides the adapter between application user records and Spring Security's `UserDetails` model; maps roles to `SimpleGrantedAuthority`; throws `UsernameNotFoundException` on missing/blank usernames; prepared with `@RequiredArgsConstructor` for constructor injection when JPA `UserRepository` is added in Step 26.
  - **Concept Mastered**: The Adapter Pattern in framework design; why Spring Security abstracts user lookup via `UserDetails` / `UserDetailsService`; why domain data (`UserDetails`, roles) is not a singleton Spring bean but instead stored in `SecurityContextHolder` (`ThreadLocal`); the 3 mechanisms of annotations (Compile-time AST in Lombok, Semantic checks in compiler, Runtime reflection in Spring).

- [x] **Step 21: Security Configuration & Filter Chain (`SecurityConfig.java`)**
  - **Date Completed**: 2026-11-18
  - **File**: `filevault/src/main/java/com/filevault/config/SecurityConfig.java`
  - **Key Features**: Configures Spring Security 6/7 `SecurityFilterChain`; disables CSRF for stateless Bearer tokens; enforces `SessionCreationPolicy.STATELESS`; configures CORS mapping for frontend clients; sets up URL authorization rules (`permitAll` vs `hasRole('ADMIN')` vs `authenticated`); inserts `JwtAuthenticationFilter` before `UsernamePasswordAuthenticationFilter`; provides `BCryptPasswordEncoder(12)` and `AuthenticationManager` beans; uses Spring Security 7 constructor-injected `DaoAuthenticationProvider`.
  - **Concept Mastered**: Filter chain pipeline ordering; why stateless REST APIs disable CSRF and HTTP sessions; cryptographic salting and computational cost in `BCrypt`; Spring Security 7 mandatory constructor injection for `DaoAuthenticationProvider` (ERR-004).

- [x] **Step 22: Bucket4j Rate Limiting Service (`RateLimitService.java`)**
  - **Date Completed**: 2026-11-18
  - **File**: `filevault/src/main/java/com/filevault/ratelimit/RateLimitService.java`
  - **Key Features**: In-memory `ConcurrentHashMap<String, Bucket>` cache for client rate-limit buckets; Token Bucket algorithm powered by Bucket4j 8.10.1; bound to `StorageProperties.RateLimit` (2 tokens burst capacity, 2 tokens/sec greedy refill); atomic non-blocking `tryConsume(String key)` returning `ConsumptionProbe` with remaining tokens and wait-time diagnostics; dual-keying strategy (`user:<username>` and `ip:<ip>`).
  - **Concept Mastered**: The Token Bucket algorithm mechanics; greedy vs interval refill; non-blocking Compare-And-Swap (CAS) concurrency in Bucket4j; per-identity rate limiting for DoS and brute-force protection.

- [x] **Step 23: Rate Limiting HTTP Filter (`RateLimitFilter.java`)**
  - **Date Completed**: 2026-11-19
  - **File**: `filevault/src/main/java/com/filevault/ratelimit/RateLimitFilter.java`
  - **Key Features**: Extends `OncePerRequestFilter` to intercept requests before reaching Spring MVC controllers; resolves client key dynamically (`user:<username>` if authenticated via `SecurityContextHolder`, falling back to `ip:<ip>`); reverse proxy support with `X-Forwarded-For` parsing; halts rejected requests with HTTP 429 Too Many Requests; writes `Retry-After: <seconds>` header; streams RFC 7807 `ErrorResponse` directly to servlet output via Jackson's `ObjectMapper`.
  - **Concept Mastered**: Filter vs. Service separation of concerns; Servlet `FilterChain` execution model (equivalent to Node.js `next()`); client IP resolution behind load balancers/proxies; direct JSON response streaming outside Spring MVC `DispatcherServlet`. Phase 3 (Security & Rate Limiting) is officially 100% complete!

### Phase 4: User & Authentication Domain
- [x] **Step 24: User Role Enum (`Role.java`)**
  - **Date Completed**: 2026-11-19
  - **File**: `filevault/src/main/java/com/filevault/modules/user/entity/Role.java`
  - **Key Features**: Type-safe Java `enum` with `ROLE_USER` and `ROLE_ADMIN` constants; strictly mapped to PostgreSQL `chk_users_role` CHECK constraint; standard Spring Security `ROLE_` prefix for automated authority resolution.
  - **Concept Mastered**: Compile-time safety with enumerations; preventing typo-based privilege escalations; difference between open-ended strings and closed sets; Spring Security RBAC conventions.

- [x] **Step 25: User JPA Entity (`User.java`)**
  - **Date Completed**: 2026-11-19
  - **File**: `filevault/src/main/java/com/filevault/modules/user/entity/User.java`
  - **Key Features**: Jakarta Persistence `@Entity` mapped to `users` PostgreSQL table; random UUID primary key (`GenerationType.UUID`) preventing enumeration attacks; unique constraints on `username` and `email`; BCrypt password hash storage; `@Enumerated(EnumType.STRING)` mapping `Role` enum to prevent ordinal corruption; quota accounting fields: `storage_quota_bytes` (10 MB default) and `used_storage_bytes`; automated audit timestamps via `@CreationTimestamp` and `@UpdateTimestamp`.
  - **Concept Mastered**: What an "Entity" means (a distinct, persistent business object); Object-Relational Mapping (ORM) and Hibernate as a bridge translating Java objects into PostgreSQL SQL tables; preventing ID enumeration attacks with UUIDs; why EnumType.STRING is mandatory.

- [x] **Step 26: User Repository (`UserRepository.java`)**
  - **Date Completed**: 2026-11-20
  - **File**: `filevault/src/main/java/com/filevault/modules/user/repository/UserRepository.java`
  - **Key Features**: Spring Data JPA repository extending `JpaRepository<User, UUID>`; provides automated CRUD operations; derived query methods `findByUsername(String username)` and `findByEmail(String email)`; existence checks `existsByUsername(String username)` and `existsByEmail(String email)`; wired into `CustomUserDetailsService` to enable real database authentication against PostgreSQL.
  - **Concept Mastered**: The Repository Pattern in Spring Data JPA; method name query derivation; the 3-tier hierarchy between Spring Data JPA (repository abstraction), JPA (Jakarta specification), and Hibernate (ORM engine); connecting `CustomUserDetailsService` to `UserRepository` for full database authentication.

- [x] **Step 27: User Profile Response DTO (`UserProfileResponse.java`)**
  - **Date Completed**: 2026-11-21
  - **File**: `filevault/src/main/java/com/filevault/modules/user/dto/UserProfileResponse.java`
  - **Key Features**: Sanitized representation of user account data; completely strips sensitive credentials (`passwordHash`); computes derived metrics (`availableStorageBytes`, `usagePercentage`); static factory method `fromEntity(User user)` for clean encapsulation and decoupling public API contracts from JPA entity changes.
  - **Concept Mastered**: Why entities must never be returned across REST endpoints (preventing credential leakage, avoiding Jackson infinite recursion on bidirectional relationships, shielding API contracts from database schema refactoring); derived fields calculation in DTOs.

- [x] **Step 28: Storage Deduplication Statistics DTO (`StorageStatsResponse.java`)**
  - **Date Completed**: 2026-11-21
  - **File**: `filevault/src/main/java/com/filevault/modules/user/dto/StorageStatsResponse.java`
  - **Key Features**: Encapsulates Content-Addressable Storage (CAS) deduplication efficiency analytics; captures logical vs physical disk consumption, bytes saved, storage ratio multiplier, and percentage savings; static factory method `of(...)` with division-by-zero boundary safety.
  - **Concept Mastered**: Contrast between physical CAS storage and logical file references; calculating storage multiplication efficiency and deduplication ratios; delivering high-value system metrics to end users and system administrators.

- [x] **Step 29: Registration Validation DTO (`RegisterRequest.java`)**
  - **Date Completed**: 2026-11-23
  - **File**: `filevault/src/main/java/com/filevault/modules/auth/dto/RegisterRequest.java`
  - **Key Features**: Input validation model for user account creation (`POST /api/v1/auth/register`); declarative Jakarta Bean Validation annotations (`@NotBlank`, `@Size`, `@Pattern`, `@Email`); enforces safe alphanumeric usernames and strong passwords (8–100 chars); integrates with `GlobalExceptionHandler` to return field-by-field RFC 7807 problem details.
  - **Concept Mastered**: Defense-in-depth input validation; protecting backend CPU from BCrypt exhaustion DoS attacks; why Jackson requires getter methods for serialization; declarative `@Target` restrictions on Java annotations.

- [x] **Step 30: Login Credentials DTO (`LoginRequest.java`)**
  - **Date Completed**: 2026-11-23
  - **File**: `filevault/src/main/java/com/filevault/modules/auth/dto/LoginRequest.java`
  - **Key Features**: Minimal credentials DTO for user login authentication (`POST /api/v1/auth/login`); validates non-blank username and password; intentionally avoids restrictive size checks to ensure backward compatibility with future password policy evolutions.
  - **Concept Mastered**: Login vs. registration validation philosophy; package visibility rules (no import required within same package); what Java `import` statements actually target (types and static members, not physical files).

- [x] **Step 31: Auth Token Response DTO (`AuthResponse.java`)**
  - **Date Completed**: 2026-11-23
  - **File**: `filevault/src/main/java/com/filevault/modules/auth/dto/AuthResponse.java`
  - **Key Features**: Standard RFC 6750 Bearer token envelope returned upon registration and login; bundles cryptographic HMAC-SHA256 JWT `accessToken`, authorization scheme (`"Bearer"`), lifespan duration `expiresIn` (seconds), and embedded `UserProfileResponse` DTO (`user`); static factory method `of(...)` encapsulating default Bearer schema.
  - **Concept Mastered**: Stateless Bearer token conventions; reducing client latency by packaging auth token and user profile in a single payload; static factory methods (Joshua Bloch's *Effective Java* Item 1) vs standard constructors.

- [x] **Step 32: Authentication Business Logic (`AuthService.java`)**
  - **Date Completed**: 2026-11-24
  - **File**: `filevault/src/main/java/com/filevault/modules/auth/service/AuthService.java`
  - **Key Features**: Central authentication service orchestrating user uniqueness validation, salted BCrypt password hashing, quota provisioning from `StorageProperties`, credential validation via `AuthenticationManager.authenticate(...)`, HMAC-SHA256 JWT token generation, and DTO conversion; `@Transactional` atomicity for registrations; `@Transactional(readOnly = true)` query optimization for logins and profile lookups.
  - **Concept Mastered**: The Service layer as business brain; Spring Security authentication handshake; why `AuthenticationManager` is used over raw custom authentication functions (provider pattern, timing attack defenses, event auditing); `@Transactional` rollback boundaries; anatomy and execution of Java JAR files.

- [x] **Step 33: Authentication REST Controller (`AuthController.java`)**
  - **Date Completed**: 2026-11-24
  - **File**: `filevault/src/main/java/com/filevault/modules/auth/controller/AuthController.java`
  - **Key Features**: Public REST API exposing `POST /api/v1/auth/register` (returns 201 Created), `POST /api/v1/auth/login` (returns 200 OK), and `GET /api/v1/auth/me` (extracts active JWT principal); declarative `@Valid` request body validation; OpenAPI 3 interactive Swagger documentation metadata via `@Tag` and `@Operation`.
  - **Concept Mastered**: The REST controller layer as public front desk; HTTP status semantics (201 Created vs 200 OK); parameter binding via `@RequestBody` and Jakarta Bean Validation activation via `@Valid`; nested generics (`ResponseEntity<ApiResponse<AuthResponse>>`); interactive documentation via OpenAPI `@Operation`. Phase 4 is 100% complete!

### Phase 5: Core File Vault & Deduplication Engine
- [x] **Step 34: Physical File Content Entity (`FileContent.java`)**
  - **Date Completed**: 2026-11-24
  - **File**: `filevault/src/main/java/com/filevault/modules/file/entity/FileContent.java`
  - **Key Features**: Jakarta Persistence entity mapping the `file_contents` relational table; Content-Addressable Storage (CAS) indexing via 64-char SHA-256 hash (`sha256_hash` UNIQUE); decoupling raw storage bytes and filesystem path from user-facing metadata; active `referenceCount` tracking with atomic `incrementRefCount()` and `decrementRefCount()` helper methods.
  - **Concept Mastered**: Content-Addressable Storage architecture; separating physical file content from logical user files; reference counting for automatic garbage collection/pruning of orphaned file blobs; primitive `long` vs wrapper `Long` in entity fields.

- [x] **Step 35: File Visibility Enum (`FileVisibility.java`)**
  - **Date Completed**: 2026-11-24
  - **File**: `filevault/src/main/java/com/filevault/modules/file/entity/FileVisibility.java`
  - **Key Features**: Type-safe Java `enum` declaring `PRIVATE`, `PUBLIC`, and `SHARED` access control levels; strictly mirrors PostgreSQL `chk_user_files_visibility` CHECK constraint; mapped via `@Enumerated(EnumType.STRING)` to prevent ordinal drift.
  - **Concept Mastered**: Compile-time type safety for access control; preventing typo privilege vulnerabilities; enum mapping strategies in JPA.

- [x] **Step 36: Folder Hierarchy Entity (`Folder.java`)**
  - **Date Completed**: 2026-11-24
  - **File**: `filevault/src/main/java/com/filevault/modules/file/entity/Folder.java`
  - **Key Features**: Jakarta Persistence entity mapping the `folders` relational table; self-referencing adjacency list model (parent_id pointing back to `Folder.java`) supporting arbitrary nested folder trees; composite unique constraint `(user_id, parent_id, name)` preventing duplicate sibling folder names; `FetchType.LAZY` optimization to avoid N+1 recursive loading.
  - **Concept Mastered**: Relational modeling of hierarchical tree structures; self-referencing `@ManyToOne` foreign keys; lazy fetching for relational trees; multi-column composite unique constraints.

- [x] **Step 37: User File Metadata Entity (`UserFile.java`)**
  - **Date Completed**: 2026-11-24
  - **File**: `filevault/src/main/java/com/filevault/modules/file/entity/UserFile.java`
  - **Key Features**: Central logical metadata entity mapping `user_files` table; connects owning `User`, physical CAS blob `FileContent`, parent `Folder`, and access scope `FileVisibility`; dual MIME-type tracking (`declaredMimeType` vs magic-byte verified `actualMimeType`) protecting against file extension spoofing; cascading constraints (`ON DELETE CASCADE` on user, `ON DELETE RESTRICT` on content, `ON DELETE SET NULL` on folder); cumulative download counter with atomic helper method.
  - **Concept Mastered**: Separation of logical files (symlinks) from physical storage blobs; dual MIME type security inspection; database cascade constraints for referential integrity.

- [x] **Step 38: File Content Repository (`FileContentRepository.java`)**
  - **Date Completed**: 2026-11-24
  - **File**: `filevault/src/main/java/com/filevault/modules/file/repository/FileContentRepository.java`
  - **Key Features**: Spring Data JPA repository extending `JpaRepository<FileContent, UUID>`; provides fast indexed lookups by SHA-256 hash (`findBySha256Hash`) powering 0-millisecond CAS deduplication; background orphan querying via `findByReferenceCount`; custom JPQL aggregation (`getTotalPhysicalStorageBytes`) utilizing `COALESCE` to guard against empty table nullability.
  - **Concept Mastered**: Why `JpaRepository<T, ID>` is extended (inheriting 30+ CRUD and pagination methods); `Optional<T>` as a null-safe container eliminating NullPointerExceptions; SQL `COALESCE` aggregation functions.

- [x] **Step 39: User File Repository (`UserFileRepository.java`)**
  - **Date Completed**: 2026-11-25
  - **File**: `filevault/src/main/java/com/filevault/modules/file/repository/UserFileRepository.java`
  - **Key Features**: Spring Data JPA repository extending both `JpaRepository<UserFile, UUID>` and `JpaSpecificationExecutor<UserFile>`; enforces multi-tenant IDOR protection via `findByIdAndUserId`; separates root (`FolderIsNull`) vs subfolder (`FolderId`) queries due to SQL `IS NULL` semantics; computes per-user logical quota usage via `sumFileSizeBytesByUserId`.
  - **Concept Mastered**: IDOR prevention via tenant-scoped queries; SQL `= NULL` vs `IS NULL` trap; `JpaSpecificationExecutor` for dynamic search; distinguishing PostgreSQL, JPA, Hibernate, and Spring Data JPA.

- [x] **Step 40: Dynamic JPA Criteria Specification (`UserFileSpecification.java`)**
  - **Date Completed**: 2026-11-25
  - **File**: `filevault/src/main/java/com/filevault/modules/file/repository/UserFileSpecification.java`
  - **Key Features**: Stateless JPA Criteria API specification builder for `UserFile`; dynamically combines optional search filters (`userId`, `filename`, `mimeType`, `visibility`, `folderId`, `minSize`, `maxSize`, `createdAfter`, `createdBefore`) into SQL `WHERE ... AND ...` predicates without combinatorial explosion of repository methods.
  - **Concept Mastered**: Java 8 lambda expressions and functional interfaces; JPA Criteria API (`Root`, `CriteriaQuery`, `CriteriaBuilder`, `Predicate`); building SQL expression trees (`cb.equal`, `cb.lower`, `cb.like`, `cb.and`) vs executing logic in Java.

- [x] **Step 41: Folder Repository (`FolderRepository.java`)**
  - **Date Completed**: 2026-11-26
  - **File**: `filevault/src/main/java/com/filevault/modules/file/repository/FolderRepository.java`
  - **Key Features**: Spring Data JPA repository for `Folder` entity; enforces tenant isolation (`findByIdAndUserId`); separates root vs subfolder listings sorted alphabetically (`OrderByNameAsc`); enforces unique sibling folder names (`existsByUserIdAndParentIsNullAndName`, `existsByUserIdAndParentIdAndName`) before insert.
  - **Concept Mastered**: Hierarchical tree querying with derived method names; alphabetical sorting via Spring Data JPA `OrderByNameAsc`; pre-insert uniqueness checks for clean `409 Conflict` API errors.

- [x] **Step 42: Disk Storage Abstraction (`StorageService.java`)**
  - **Date Completed**: 2026-11-26
  - **File**: `filevault/src/main/java/com/filevault/modules/file/service/StorageService.java`
  - **Key Features**: Pure interface defining physical CAS storage operations (`store`, `loadAsResource`, `delete`, `exists`); uses `InputStream` and Spring `Resource` for memory-safe streaming rather than `byte[]`; decouples vault business logic from physical storage medium.
  - **Concept Mastered**: Dependency Inversion Principle (DIP) vs Dependency Injection (DI) and IoC; constructor vs setter vs field injection; Spring MVC `DispatcherServlet` request lifecycle; streaming I/O via `Resource`.

- [x] **Step 43: Local Disk CAS Storage Implementation (`LocalStorageServiceImpl.java`)**
  - **Date Completed**: 2026-11-26
  - **File**: `filevault/src/main/java/com/filevault/modules/file/service/LocalStorageServiceImpl.java`
  - **Key Features**: Concrete local-disk CAS implementation of `StorageService`; Git-style 2-level directory sharding (`xx/yy/<sha256>`) preventing single-folder OS bottlenecks; idempotent writes skipping existing blobs; strict `.normalize()` + `.startsWith(rootLocation)` path-traversal defense; streaming `UrlResource` reads and `Files.deleteIfExists` physical disk deletion.
  - **Concept Mastered**: 2-level CAS directory sharding; path traversal security defense; Java NIO `Path` vs `Files.deleteIfExists` actual disk deletion behavior.

- [x] **Step 44: File Metadata Response DTO (`FileResponse.java`)**
  - **Date Completed**: 2026-11-26
  - **File**: `filevault/src/main/java/com/filevault/modules/file/dto/FileResponse.java`
  - **Key Features**: Sanitized response DTO for `UserFile` API payloads; flattens `sha256Hash` from `FileContent` and nullable `folderId`/`folderName` from `Folder`; static factory method `fromEntity(UserFile)` preventing lazy-loading errors and infinite JSON recursion.
  - **Concept Mastered**: Flattening JPA entity graphs into safe API DTOs; null-safe ternary extraction for optional folder associations; dependency-ordered DTO creation prior to service layer.

- [x] **Step 45: File Search & Filter Criteria DTO (`FileSearchCriteria.java`)**
  - **Date Completed**: 2026-11-26
  - **File**: `filevault/src/main/java/com/filevault/modules/file/dto/FileSearchCriteria.java`
  - **Key Features**: Query-parameter binding DTO encapsulating optional search filters (`filename`, `mimeType`, `visibility`, `folderId`, `minSize`, `maxSize`, `createdAfter`, `createdBefore`); uses `@NoArgsConstructor` + `@Setter` for Spring MVC URL query string binding and `@Min(0)` validation on size bounds.
  - **Concept Mastered**: Spring MVC HTTP GET query-parameter binding (`@NoArgsConstructor` + setters) vs JSON `@RequestBody` deserialization.

- [x] **Step 46: Upload Summary & Deduplication Notice DTO (`UploadResponse.java`)**
  - **Date Completed**: 2026-11-26
  - **File**: `filevault/src/main/java/com/filevault/modules/file/dto/UploadResponse.java`
  - **Key Features**: Upload response DTO wrapping `FileResponse` alongside CAS deduplication indicators (`deduplicated`, `bytesSaved`, `deduplicationNote`); static factory method `of(UserFile, boolean)` encapsulating bytes-saved calculation.
  - **Concept Mastered**: Designing transparent API feedback for Content-Addressable Storage deduplication.

- [x] **Step 47: Folder Creation Request DTO (`CreateFolderRequest.java`)**
  - **Date Completed**: 2026-11-26
  - **File**: `filevault/src/main/java/com/filevault/modules/file/dto/CreateFolderRequest.java`
  - **Key Features**: Inbound validation DTO for virtual folder creation; enforces `@NotBlank`, `@Size(1..255)`, and `@Pattern` blocking slashes (`/` and `\`); optional `parentId` supporting root or nested directory creation.
  - **Concept Mastered**: Regex-based path-character sanitization in Bean Validation DTOs.

- [x] **Step 48: Core Vault & Deduplication Service (`FileService.java`)**
  - **Date Completed**: 2026-11-28
  - **File**: `filevault/src/main/java/com/filevault/modules/file/service/FileService.java`
  - **Key Features**: Central vault orchestrator implementing quota enforcement, Apache Tika magic-byte MIME verification, streaming SHA-256 CAS deduplication, reference-counted deletion (`referenceCount == 0` triggers physical disk pruning), dynamic Criteria search, virtual folder CRUD, and storage statistics.
  - **Concept Mastered**: Atomic CAS deduplication workflow; Java `record` types (`FileDownload`, `FolderSummary`); Java Streams `.stream().map(...).toList()` entity-to-DTO transformation; flushing `UserFile` deletion before `FileContent` pruning to satisfy `ON DELETE RESTRICT`.

- [x] **Step 49: File Management REST Controller (`FileController.java`)**
  - **Date Completed**: 2026-11-28
  - **File**: `filevault/src/main/java/com/filevault/modules/file/controller/FileController.java`
  - **Key Features**: Protected `/api/v1/files/**` REST API exposing multipart file upload, streaming `Resource` download with `Content-Disposition` attachment headers, metadata lookup, directory listing, paginated dynamic Criteria search (`@ModelAttribute` + `Pageable`), deletion, virtual folder CRUD, and deduplication stats.
  - **Concept Mastered**: `@PathVariable` vs `@RequestParam` vs `@ModelAttribute` vs `@RequestBody`; multipart file uploads; Spring Data `Pageable` pagination; end-to-end dynamic search pipeline. Phase 5 is 100% complete!

### Phase 6: Sharing, Access Control & Public Downloads
- [x] **Step 50: Explicit File Share Entity (`FileShare.java`)**
  - **Date Completed**: 2026-11-29
  - **File**: `filevault/src/main/java/com/filevault/modules/share/entity/FileShare.java`
  - **Key Features**: Join entity mapping `file_shares` table; connects `UserFile` and recipient `User` (`sharedWithUser`) with `SharePermission` (`READ`, `DOWNLOAD`); composite unique constraint `(file_id, shared_with_user_id)` preventing duplicate grants.
  - **Concept Mastered**: Modeling many-to-many relationships with extra attributes via a dedicated Join Entity.

- [x] **Step 51: File Share Repository (`FileShareRepository.java`)**
  - **Date Completed**: 2026-11-29
  - **File**: `filevault/src/main/java/com/filevault/modules/share/repository/FileShareRepository.java`
  - **Key Features**: Spring Data JPA repository for `FileShare` supporting bidirectional lookups (`findByFileId`, `findBySharedWithUserId`), permission verification/upserts (`findByFileIdAndSharedWithUserId`), revocation (`deleteByFileIdAndSharedWithUserId`), and active-share existence checks (`existsByFileId`).
  - **Concept Mastered**: Bidirectional join-table queries ("Shared By Me" vs "Shared With Me") and automatic visibility state cleanup.

- [x] **Step 52: Share Request DTO (`ShareRequest.java`)**
  - **Date Completed**: 2026-11-29
  - **File**: `filevault/src/main/java/com/filevault/modules/share/dto/ShareRequest.java`
  - **Key Features**: Inbound validation DTO accepting `targetUsername` (`@NotBlank`) and `SharePermission` (`@NotNull`); avoids exposing internal UUIDs to end users.
  - **Concept Mastered**: `@NotBlank` (Strings) vs `@NotNull` (Enums/Objects) in Jakarta Bean Validation.

- [x] **Step 53: File Sharing & Access Control Service (`ShareService.java`)**
  - **Date Completed**: 2026-11-29
  - **File**: `filevault/src/main/java/com/filevault/modules/share/service/ShareService.java`
  - **Key Features**: Access-control and sharing engine supporting upsert user-to-user shares, permission enforcement (`READ` vs `DOWNLOAD`), share revocation with automatic `SHARED` -> `PRIVATE` fallback, visibility updates, and public/shared streaming downloads.
  - **Concept Mastered**: Upsert persistence pattern; Java `record` types with static factory methods (`ShareSummary.fromEntity`); multi-condition authorization gates (`!isOwner && !isPublic`).

- [x] **Step 54: Sharing & Public Download REST Controller (`ShareController.java`)**
  - **Date Completed**: 2026-11-29
  - **File**: `filevault/src/main/java/com/filevault/modules/share/controller/ShareController.java`
  - **Key Features**: Exposes `/api/v1/shares/**` REST endpoints for user-to-user sharing, revocation, "Shared With Me" listing, HTTP `PATCH` visibility toggles, authenticated shared downloads, and unauthenticated public downloads (`/api/v1/shares/public/{fileId}/download`).
  - **Concept Mastered**: HTTP `PATCH` for partial resource updates; separating authenticated vs `permitAll()` public routes in the same controller; DRY download response helper. Phase 6 is 100% complete!

### Phase 7: Admin Panel & Audit Logging
- [x] **Step 55: Admin System Analytics & Oversight Service (`AdminService.java`)**
  - **Date Completed**: 2026-11-30
  - **File**: `filevault/src/main/java/com/filevault/modules/admin/service/AdminService.java`
  - **Key Features**: Admin-only service providing platform-wide CAS deduplication analytics (`getSystemStorageStats`), paginated user/file listings (`Page<T>` + `Pageable`), user storage quota updates, and moderation file deletion with quota refund and CAS pruning.
  - **Concept Mastered**: Pagination (`Page<T>`, `Pageable`); Java method references (`FileResponse::fromEntity`); `Optional.orElseThrow` vs `if/else` null handling; static factory `fromEntity` pattern.

- [x] **Step 56: Admin REST Controller (`AdminController.java`)**
  - **Date Completed**: 2026-11-30
  - **File**: `filevault/src/main/java/com/filevault/modules/admin/controller/AdminController.java`
  - **Key Features**: Exposes `/api/v1/admin/**` endpoints restricted to `ROLE_ADMIN`; provides global CAS stats (`/stats`), paginated user & file listings (`/users`, `/files`), quota adjustments (`PATCH /users/{userId}/quota`), and moderation file deletion (`DELETE /files/{fileId}`).
  - **Concept Mastered**: `@PageableDefault` query parameter binding; RBAC enforcement on `/api/v1/admin/**` via Spring Security.

---

## 📋 Roadmap Checklist

### Phase 1: Project Setup & Infrastructure
- [x] Step 1: `filevault/pom.xml`
- [x] Step 2: `docker-compose.yml` (PostgreSQL 16 container, healthchecks, persistent volumes)
- [x] Step 3: `filevault/src/main/resources/application.yaml` (Database credentials, JWT keys, upload limits, profiles)
- [x] Step 4: `V1__initial_schema.sql` (Flyway migration: users, folders, file_contents, user_files, file_shares, file_tags, audit_logs)

### Phase 2: Common Foundation & Error Handling
- [x] Step 5: `FilevaultApplication.java`
- [x] Step 6: `ApiResponse.java` (Standard generic JSON envelope)
- [x] Step 7: `ErrorResponse.java` (RFC 7807 problem details)
- [x] Step 8: `AppException.java` (Base runtime business exception)
- [x] Step 9: `ResourceNotFoundException.java` (404 handler)
- [x] Step 10: `StorageQuotaExceededException.java` (Quota exceeded exception)
- [x] Step 11: `InvalidFileException.java` (MIME mismatch / corrupted file)
- [x] Step 12: `RateLimitExceededException.java` (429 Rate limit exception)
- [x] Step 13: `GlobalExceptionHandler.java` (Centralized @RestControllerAdvice)
- [x] Step 14: `HashUtils.java` (Streaming SHA-256 CAS utility)
- [x] Step 15: `MimeTypeDetector.java` (Magic-byte validator via Apache Tika)

### Phase 3: Security & Rate Limiting
- [x] Step 16: `OpenApiConfig.java` (Swagger / OpenAPI 3 interactive documentation)
- [x] Step 17: `StorageProperties.java` (Type-safe configuration for storage & quotas)
- [x] Step 18: `JwtTokenProvider.java` (JWT generation, validation & claims)
- [x] Step 19: `JwtAuthenticationFilter.java` (Bearer token extraction filter)
- [x] Step 20: `CustomUserDetailsService.java` (Spring Security UserDetails adapter)
- [x] Step 21: `SecurityConfig.java` (SecurityFilterChain, CORS & password encoder)
- [x] Step 22: `RateLimitService.java` (Bucket4j token bucket manager)
- [x] Step 23: `RateLimitFilter.java` (Per-user rate limiting HTTP filter)

### Phase 4: User & Authentication Domain
- [x] Step 24: `Role.java` (Role enum: ROLE_USER, ROLE_ADMIN)
- [x] Step 25: `User.java` (User JPA Entity)
- [x] Step 26: `UserRepository.java` (User database queries)
- [x] Step 27: `UserProfileResponse.java` (User info and quota DTO)
- [x] Step 28: `StorageStatsResponse.java` (Deduplication savings statistics DTO)
- [x] Step 29: `RegisterRequest.java` (Registration validation DTO)
- [x] Step 30: `LoginRequest.java` (Login credentials DTO)
- [x] Step 31: `AuthResponse.java` (JWT token response DTO)
- [x] Step 32: `AuthService.java` (Authentication business logic)
- [x] Step 33: `AuthController.java` (Auth REST endpoints /api/v1/auth)

### Phase 5: Core File Vault & Deduplication Engine
- [x] Step 34: `FileContent.java` (Physical file content entity - CAS)
- [x] Step 35: `FileVisibility.java` (Visibility enum: PRIVATE, PUBLIC, SHARED)
- [x] Step 36: `Folder.java` (Folder hierarchy entity)
- [x] Step 37: `UserFile.java` (Logical file metadata entity)
- [x] Step 38: `FileContentRepository.java` (CAS hash queries)
- [x] Step 39: `UserFileRepository.java` (User file queries & storage calculation)
- [x] Step 40: `UserFileSpecification.java` (Dynamic JPA Criteria for filtering)
- [x] Step 41: `FolderRepository.java` (Folder hierarchy queries)
- [x] Step 42: `StorageService.java` (Disk file read/write abstraction)
- [x] Step 43: `LocalStorageServiceImpl.java` (Local disk storage implementation)
- [x] Step 44: `FileResponse.java` (Detailed file metadata DTO)
- [x] Step 45: `FileSearchCriteria.java` (Search & filter parameter DTO)
- [x] Step 46: `UploadResponse.java` (Upload summary & deduplication notice DTO)
- [x] Step 47: `CreateFolderRequest.java` (Folder creation request DTO)
- [x] Step 48: `FileService.java` (Core vault logic: dedup, upload, delete, stats)
- [x] Step 49: `FileController.java` (File management REST endpoints /api/v1/files)

### Phase 6: Sharing, Access Control & Public Downloads
- [x] Step 50: `FileShare.java` (Explicit user share entity)
- [x] Step 51: `FileShareRepository.java` (Share queries)
- [x] Step 52: `ShareRequest.java` (Share file DTO)
- [x] Step 53: `ShareService.java` (Public/private/user sharing logic)
- [x] Step 54: `ShareController.java` (Sharing REST endpoints /api/v1/shares)

### Phase 7: Admin Panel & Audit Logging
- [x] Step 55: `AdminService.java` (System-wide analytics & file oversight)
- [x] Step 56: `AdminController.java` (Admin REST endpoints /api/v1/admin)
- [ ] Step 57: `AuditLog.java` (Audit event entity)
- [ ] Step 58: `AuditLogRepository.java` (Audit queries)
- [ ] Step 59: `AuditService.java` (Asynchronous audit event recorder)

---

## 💡 How to Resume This Project
When resuming, inspect this file:
1. Check **Current Status** -> tells you the exact step to start on.
2. Read the corresponding section in [PROJECT_BLUEPRINT_AND_CONCEPTS.md](file:///home/rzn/Projects/filevault_java/PROJECT_BLUEPRINT_AND_CONCEPTS.md).
