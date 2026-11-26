# Production-Grade Java Backend: Setup & Engineering Guide

This guide details the complete foundational setup required for a production-grade enterprise Java backend application. Use this reference for this project and any future backend you build in Java.

---

## 1. Core Technology Stack Selection

| Layer | Standard Selection | Why in Production? |
| :--- | :--- | :--- |
| **Language** | **Java 21 (LTS)** | Record classes, Virtual Threads (Project Loom) for high concurrency I/O, pattern matching, sealed classes, and long-term enterprise support. |
| **Framework** | **Spring Boot 3.3+** | Industry standard, robust dependency injection, production-ready starter libraries, Spring Data JPA, Spring Security, Spring Validation. |
| **Build Tool** | **Maven** (or Gradle) | Predictable, declarative dependency management (`pom.xml`), widely supported by CI/CD pipelines and static analyzers. |
| **Database** | **PostgreSQL 16** | Robust relational ACID guarantees, powerful indexing (B-Tree, GIN, Hash), support for UUID, JSONB, and full-text search. |
| **DB Migrations** | **Flyway** | Version-controlled, idempotent database schema migrations. Eliminates `ddl-auto: update` hazards in production. |
| **API Documentation** | **Springdoc OpenAPI (Swagger 3)** | Automatically generates OpenAPI specifications and interactive UI (`/swagger-ui.html`) from Java controllers and annotations. |
| **File Inspection** | **Apache Tika** | Detects actual file MIME types via "magic numbers" (binary headers) rather than trusting untrusted client file extensions. |
| **Rate Limiting** | **Bucket4j** | Implements the Token Bucket algorithm in-memory or backed by Redis for distributed nodes to enforce strict throughput limits. |
| **Testing** | **JUnit 5 + Mockito + Testcontainers** | Production testing requires unit tests (Mockito) and real integration tests running temporary PostgreSQL instances in Docker containers via Testcontainers. |

---

## 2. Recommended Directory Architecture

A clean, modular package-by-feature or clean layered architecture ensures maintainability and clear separation of concerns:

```text
src/
├── main/
│   ├── java/com/filevault/
│   │   ├── config/              # Security, CORS, Swagger, Bean configs
│   │   ├── common/              # Global exceptions, base models, responses, utilities
│   │   │   ├── exception/       # Custom business exceptions & GlobalExceptionHandler
│   │   │   ├── dto/             # Standard ApiResponse, ErrorResponse, PageResponse
│   │   │   └── util/            # SHA-256 hasher, FileValidator utils
│   │   ├── security/            # JWT filters, UserDetails, AuthenticationManager
│   │   ├── ratelimit/           # Bucket4j filter, RateLimit interceptor
│   │   └── modules/             # Feature modules (Domain-driven)
│   │       ├── auth/            # Registration, Login, Token generation
│   │       ├── user/            # User entity, quota tracking, user repository
│   │       ├── file/            # Core vault: Upload, deduplication, metadata, storage
│   │       │   ├── controller/
│   │       │   ├── dto/
│   │       │   ├── entity/
│   │       │   ├── repository/
│   │       │   └── service/
│   │       ├── share/           # Sharing permissions, links, download tracking
│   │       └── admin/           # Admin analytics, global usage, audit logs
│   └── resources/
│       ├── db/migration/        # Flyway SQL migration scripts (V1__, V2__, etc.)
│       ├── application.yml      # Base configuration
│       ├── application-dev.yml  # Local dev profile
│       └── application-prod.yml # Production profile (Env variable driven)
└── test/
    └── java/com/filevault/      # Unit and integration test suites
```

---

## 3. Production Readiness Checklist for Any Java Backend

### A. Configuration Management
- **Never hardcode secrets**: Database credentials, JWT secrets, and storage paths must be injected via environment variables (`${DB_PASSWORD}`, `${JWT_SECRET}`).
- **Profile segregation**: Distinct profiles (`dev`, `test`, `prod`) using `application-{profile}.yml`.

### B. Database Schema Evolution
- **Never rely on `spring.jpa.hibernate.ddl-auto=update` in production**: Schema changes must be tracked incrementally using Flyway scripts (e.g. `V1__init_schema.sql`, `V2__add_indexes.sql`).

### C. Error Handling and API Contracts
- Standardized REST response wrappers (`ApiResponse<T>`) for consistent HTTP bodies.
- A centralized `@RestControllerAdvice` that traps exceptions (e.g. `NotFoundException`, `QuotaExceededException`, `DuplicateResourceException`, validation errors) and returns appropriate HTTP status codes (400, 401, 403, 404, 409, 429, 500) with timestamp, error code, and descriptive messages.

### D. Security & Input Sanitization
- Proper password hashing using **BCrypt** with configurable cost factors.
- JWT-based stateless authentication with token expiration and signature validation.
- File upload safeguards:
  - Binary header validation (preventing polyglot files / renamed malicious executables).
  - Maximum upload size enforcement at both servlet and application layer.
  - Path traversal protection (preventing `../../etc/passwd` injection).

### E. Concurrency & Data Consistency
- Atomic database operations for reference counting and quota deduction (using database transactions `@Transactional` and row locks where appropriate).
- Avoid in-memory state when scaling horizontally; store persistent state in the database or Redis.

### F. Observability & Health Checks
- **Spring Boot Actuator** enabled with `/actuator/health`, `/actuator/metrics`, and `/actuator/info` endpoints.
- Structured logging using Logback/SLF4J with Correlation/Trace IDs for tracing incoming requests.

---

## 4. Required Dependencies (`pom.xml` summary)

When you initialize your project, the primary dependencies to include are:
1. `spring-boot-starter-web`: Spring MVC and embedded Tomcat.
2. `spring-boot-starter-data-jpa`: Spring Data JPA with Hibernate.
3. `spring-boot-starter-security`: Authentication and authorization.
4. `spring-boot-starter-validation`: Jakarta Bean Validation (`@NotNull`, `@Size`, etc.).
5. `spring-boot-starter-actuator`: Health check and metrics.
6. `postgresql`: PostgreSQL JDBC driver.
7. `flyway-core` + `flyway-database-postgresql`: Database versioning.
8. `jjwt-api`, `jjwt-impl`, `jjwt-jackson`: JWT generation and parsing.
9. `bucket4j-core`: High-performance rate limiting.
10. `tika-core`: MIME type magic byte detection.
11. `springdoc-openapi-starter-webmvc-ui`: OpenAPI 3 / Swagger documentation.
12. `lombok` (optional but recommended): Eliminates boilerplate getters/setters/constructors.
13. `testcontainers` & `testcontainers-postgresql`: Automated containerized integration testing.
