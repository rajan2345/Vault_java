# 🤖 Agent Handoff & Session Catch-Up Briefing

> 📌 **For Any Unfamiliar Agent**: Read this file + [GEMINI.md](file:///home/rzn/Projects/filevault_java/GEMINI.md) **first** before doing anything else. Everything you need to resume seamlessly without breaking user rules or losing context is below.

---

## 1. Strict Operating Rules (Summary of `GEMINI.md`)
1. **NO DIRECT CODE EDITS IN `filevault/`**: The user writes **100% of application code** (`*.java`, `*.yaml`, `*.sql`, `*.html`, `pom.xml`) manually to achieve SDE-1 mastery. Provide code **in chat only, one file at a time**.
2. **NO AUTONOMOUS TERMINAL COMMANDS**: The user runs **all** `mvn`/`./mvnw`, `docker`, `psql`, `curl`, and `git` commands. Give exact commands in chat with a 1-line explanation of each flag.
3. **ALWAYS PERSIST DOCUMENTATION** (these are the ONLY files you may edit):
   - **Phase A** (Design, trade-offs, internals) $\rightarrow$ **`DESIGN_1.md`** + **`TECH_STACK.md`**
   - **Phase B** (Per-file concept + line-by-line breakdown) $\rightarrow$ **`NOTES_6.md`**
   - **Phase C** (Verify, sync, interview grill) $\rightarrow$ **`IDEA.md`** (`[x]`), **`DEMO_GUIDE.md`**, **`ERROR_TRACKER.md`**, and **`AGENT_HANDOFF.md`**
   - **Chat Q&A** $\rightarrow$ **`MISC_3.md`**

---

## 2. Project Identity & Verified Baseline
- **Stack**: Java 27, Spring Boot `4.1.2` (Jackson 3 `tools.jackson.databind.*`, Spring Security 7), PostgreSQL 16 (Docker Compose), Flyway (`V1__initial_schema.sql`), Apache Tika, Bucket4j, JJWT, springdoc OpenAPI 3.
- **Paths**: Repo root `/home/rzn/Projects/filevault_java` | Spring Boot app `/home/rzn/Projects/filevault_java/filevault` | Port `8080`.
- **Implemented MVP (Phases 1–7, Verified via `curl` & `psql`)**:
  - Stateless JWT auth + BCrypt + `ROLE_USER` / `ROLE_ADMIN` (`SecurityConfig`, `JwtAuthenticationFilter`)
  - SHA-256 CAS deduplication (`file_contents` + `user_files` + 2-level sharded `./storage/ab/cd/<hash>`) + `ON DELETE RESTRICT` + `flush()` safe delete
  - Apache Tika magic-byte detection (`MimeTypeDetector` with 8 KB `mark`/`reset`)
  - Folders + dynamic JPA `Specification` search + user storage quotas
  - Explicit sharing (`READ` vs `DOWNLOAD`, `PRIVATE`/`SHARED`/`PUBLIC`)
  - Bucket4j token-bucket `RateLimitFilter` (keyed `user:` vs `ip:`, bypassing `/swagger-ui`, `/v3/api-docs`, `/api-docs`, `/actuator`)
  - `AdminController` stats + `AuditService` (`audit_logs`)
- **Known Current Codebase Boundaries (Do Not Misstate)**:
  - `FilevaultApplication` does **not** yet have `@EnableAsync`, and `AuditService` is not yet wired into `AuthService`/`FileService`/`ShareService`.
  - `MimeTypeDetector.isMimeTypeConsistent` is defined but not yet enforced as a hard upload rejection in `FileService`.
  - `application.yaml` currently has `rate-limit.capacity: 50` (raised from `2` for manual testing) and `default-user-quota-bytes: 10485760` (10 MB).

---

## 3. Document Map
| File | Purpose |
| :--- | :--- |
| [GEMINI.md](file:///home/rzn/Projects/filevault_java/GEMINI.md) | Mandatory agent constraints & 3-phase workflow |
| [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md) | Feature backlog (Tiers 1–6) |
| [DESIGN_1.md](file:///home/rzn/Projects/filevault_java/DESIGN_1.md) | Active Phase A system design & internals archive |
| [NOTES_6.md](file:///home/rzn/Projects/filevault_java/NOTES_6.md) | Active Phase B per-file line-by-line explanations |
| [TECH_STACK.md](file:///home/rzn/Projects/filevault_java/TECH_STACK.md) | "Why this tech stack & why not alternatives?" |
| [MISC_3.md](file:///home/rzn/Projects/filevault_java/MISC_3.md) | Active technical Q&A archive |
| [ERROR_TRACKER.md](file:///home/rzn/Projects/filevault_java/ERROR_TRACKER.md) | Real bugs (`ERR-001`–`ERR-006`) for STAR interview answers |
| [DEMO_GUIDE.md](file:///home/rzn/Projects/filevault_java/DEMO_GUIDE.md) | Live & no-laptop GitHub demo playbook |
| [PROJECT_BLUEPRINT_AND_CONCEPTS.md](file:///home/rzn/Projects/filevault_java/PROJECT_BLUEPRINT_AND_CONCEPTS.md) | High-level architecture & evolution blueprint |
| `.agents/skills/project-interview-skill/SKILL.md` | Installed interview-prep skill (outputs to `interview-prep/`) |

---

## 4. 🚦 Current Resume Position

- **Active Feature**: Next in Recommended SDE-1 Order: **Idea #17 — Redis Distributed Caching (`@Cacheable` / `@CacheEvict`) & Distributed Bucket4j Rate Limiting** ([IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md)).
- **Completed**:
  - Phases 1–7 MVP
  - **Idea #1 — View-Only Multi-Media Content Previewer** (`C06`, `B6`, `Q8–Q11` in `interview-prep/`).
  - **Idea #12 — Expiring Share Links & Live `@EnableAsync` Audit Trail** (`V2__add_share_expiry.sql`, `FileShare`, `ShareRequest`, `@EnableAsync`, `ShareService`, `FileService`, `AdminController`).
  - **Idea #28 — CAS Concurrency Race Protection & `Idempotency-Key`** (`V3__add_idempotency_keys.sql`, `IdempotencyKey`, `IdempotencyKeyRepository`, `FileContentRepository` atomic `UPSERT` + `PESSIMISTIC_WRITE`, `FileService`, `FileController`). Verified via Flyway `V3`, `curl`, and `psql`.
- **Next Immediate Step**: Start **Phase A** of **Idea #17** (Redis Distributed Caching + Distributed Rate Limiting).
  - **Remaining files in Idea #28**:
    1. `V3__add_idempotency_keys.sql`
    2. `IdempotencyKey.java` + `IdempotencyKeyRepository.java`
    3. `FileContentRepository.java` (atomic PostgreSQL `UPSERT` + `PESSIMISTIC_WRITE` finder)
    4. `FileService.java` + `FileController.java` (`Idempotency-Key` header + atomic CAS upsert/delete)
