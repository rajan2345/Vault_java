# Secure File Vault: Technical Questions & Architectural Archive (Part 4)

> 📌 *Continuation of archived `MISC*.md` files. Preserves chat questions, architectural clarifications, and deep technical explanations for Tiers 1–6.*

---

Q-1: Where do "Under-the-Hood Internals" go—should I create a separate file for them, or are they already covered inside our existing files?

### No Extra File Needed — They Live in Two Clear Places

Creating another separate file just for internals would scatter your study material and add unnecessary clutter. Instead, under-the-hood internals are cleanly split between two existing files based on *level*:

| Level of Detail | Where It Lives | Example (for Idea #1) |
| :--- | :--- | :--- |
| **1. Architecture & Request-Pipeline Internals** *(Phase A)* | **[DESIGN_1.md](file:///home/rzn/Projects/filevault_java/DESIGN_1.md)** | How `ResourceRegionHttpMessageConverter` turns a `Range` header into `206 Partial Content`, why `nosniff` + blocking `image/svg+xml` stops Stored XSS, and how `fetch()` + `Blob` URLs avoid leaking JWTs in query strings. |
| **2. Code, Annotation & Syntax Internals** *(Phase B)* | **[NOTES_6.md](file:///home/rzn/Projects/filevault_java/NOTES_6.md)** | Line-by-line breakdown of every method, annotation (`@Transactional(readOnly = true)`, `HttpRange`, `ContentDisposition.inline()`), and Spring/Hibernate execution inside each Java file. |
| **3. Quick Tech-Stack Comparison** | **[TECH_STACK.md](file:///home/rzn/Projects/filevault_java/TECH_STACK.md)** | Concise *"Why X over Y?"* tables + 1-line interview pitches. |

*(And whenever you have a specific deep-dive question like "How does Tomcat stream bytes without OOM?", it gets archived right here in `MISC_3.md`!)*

---

Q-2: Provide 5 Google-style (XYZ) resume bullets tailored specifically for the Sapiens Associate Software Engineer JD (`Associate Software Engineer.pdf`), leveraging both implemented Secure File Vault features and strategic upcoming features from `IDEA.md`.

### Why These 5 Bullets Match Sapiens + Google's XYZ Formula
- **Google's XYZ Formula**: *Accomplished **[X]** as measured by **[Y]**, by doing **[Z]**.*
- **Sapiens JD Priorities**:
  1. Cloud-native **Java / REST APIs / SQL / HTML-JS** feature building
  2. **System design & API contracts**
  3. **Security-by-design & threat modeling** (plus **insurance / financial compliance**)
  4. **CI/CD automation**
  5. **Automated unit, integration & component testing**

### 5 Tailored Resume Bullets (Copy-Paste Ready)

1. **Deduplicated REST Backend & API Architecture (`Core + IDEA #3`)**
   > Architected a multi-user SaaS file-vault REST API using **Java 27, Spring Boot, Spring Data JPA, and PostgreSQL**, separating logical metadata from SHA-256 content-addressable blobs (`ON DELETE RESTRICT` + reference counting) to eliminate **100% of duplicate physical storage writes** across identical uploads while keeping storage providers decoupled behind a `StorageService` interface for S3/presigned-URL migration.

2. **Threat-Modeled API Security & Media Streaming (`Core + IDEA #1`)**
   > Hardened upload and sharing endpoints against file spoofing, IDOR, XSS, and burst abuse by engineering a stateless **JWT/BCrypt** security chain, an **8 KB streaming Apache Tika** magic-byte detector, a **Bucket4j** token-bucket rate limiter (`429` + `Retry-After`), and an inline **HTTP `206 Partial Content` (`ResourceRegion`)** preview pipeline blocking SVG/HTML XSS payloads for an HTML/JS viewer.

3. **Compliance-Grade Auditability & Zero-Retention Workflows (`Core + IDEA #12, #23, #24`)** *(Insurance / FinTech Fit!)*
   > Built non-repudiation security telemetry and document-integrity primitives using **Flyway** versioned SQL migrations, hash-chained `audit_logs`, signed SHA-256 integrity receipts, and expiring zero-retention KYC dropzone controls—aligning data traceability with financial and insurance compliance baselines.

4. **SQL Optimization, OOP Exception Handling & Dynamic Search (`Core`)**
   > Engineered type-safe dynamic multi-criteria search (`filename`, MIME, size, date ranges) and structured **RFC 7807** API error contracts across **15+ REST endpoints** using **JPA `Specification`**, PostgreSQL composite indexes, `Pageable` pagination, and centralized `@RestControllerAdvice` exception handling.

5. **Automated Quality Engineering & CI/CD Pipeline (`IDEA #20`)**
   > Enforced build integrity and regression safety across every commit by automating **Maven** compilation, **JUnit 5 / Mockito** unit suites, **Testcontainers (PostgreSQL + Flyway)** integration tests, and **SAST/dependency checks** inside a **GitHub Actions** CI/CD pipeline.

*(Implementation Status Check: Bullets 1 and 4 are mostly implemented today; Bullet 2 finishes with Idea #1; Bullet 3 builds on `AuditService` via Idea #12/#23/#24; Bullet 5 requires Idea #20—build Idea #1 and Idea #20 right away before sending out your resume so every claim is 100% verifiable in an interview!)*

---

Q-3: Compress those 5 Sapiens-tailored Google XYZ resume bullets to 2–3 lines max per bullet without losing any technical substance.

1. **Cloud-Native Backend Architecture & CAS Storage (`Core + IDEA #3`)**
   - Architected a Java 27 / Spring Boot REST API with PostgreSQL (`ON DELETE RESTRICT` + SHA-256 CAS reference counting), eliminating **100% of duplicate physical writes** behind a `StorageService` interface ready for S3 presigned URLs.

2. **Threat-Modeled API Security & Streaming Media (`Core + IDEA #1`)**
   - Secured **15+ REST endpoints** against spoofing, IDOR, XSS, and bursts using stateless JWT/BCrypt, an **8 KB Apache Tika** magic-byte detector, Bucket4j `429` rate limiting, and `206 Partial Content` inline media streaming for an HTML/JS viewer.

3. **Compliance Auditability & Zero-Retention Integrity (`Core + IDEA #12, #23, #24`)**
   - Engineered compliance-grade traceability via **Flyway** SQL migrations, hash-chained `audit_logs`, HMAC-signed SHA-256 integrity receipts, and expiring zero-retention KYC dropzones for full-lifecycle insurance/fintech data accountability.

4. **Dynamic SQL Filtering & Centralized Exception Handling (`Core`)**
   - Built SQL-injection-safe multi-criteria file search and **RFC 7807** error contracts using **JPA `Specification`**, composite PostgreSQL indexes, DB-level `Pageable` pagination, and `@RestControllerAdvice`.

5. **Automated Quality Engineering & CI/CD Pipeline (`IDEA #20`)**
   - Enforced release integrity across commits via a **GitHub Actions CI/CD** pipeline running Maven builds, **JUnit 5 / Mockito** unit suites, **Testcontainers (PostgreSQL + Flyway)** integration tests, and SAST scans.
