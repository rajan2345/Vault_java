# C05: Dynamic Search (`Specification`), Flyway & Async Audit Trail

> **Course Type**: Core
> **Navigation**: [Back to Study Guide](../filevault/guide.md) | Prerequisites: [C01](./C01-cas-deduplication.md), [C04](./C04-stateless-jwt-rbac.md) | Next: Back to [Study Guide](../filevault/guide.md)
> **Maps To**: B5 | [Q7 in Interview Q&A](../filevault/interview-qa.md#q7-how-do-dynamic-search-and-async-audit-logging-work)

---

## Lesson Focus
Understand how Flyway manages immutable PostgreSQL schema evolution, how JPA `Specification` builds SQL-injection-safe dynamic filters, and how `AuditService` is structured for non-blocking audit logging (including the exact `@EnableAsync` wiring boundary in the current codebase).

---

## Source Code Walkthrough

1. **Flyway Schema & Composite Indexes** — `filevault/src/main/resources/db/migration/V1__initial_schema.sql`:
   - `user_files` (`L86–L91`): Dedicated indexes on `user_id`, `content_id`, `folder_id`, `visibility`, `created_at`, and composite `(user_id, filename)`.
   - `audit_logs` (`L129–L141`): `user_id` uses `ON DELETE SET NULL` and `file_id` has **no foreign key**, intentionally preserving compliance history even after a user or file is deleted.
2. **Dynamic Filtering with JPA `Specification`** — `FileService.java` (`searchFiles`, `L286–L299`) & `UserFileSpecification.java`:
   - Combines optional `filename`, `mimeType`, `visibility`, `folderId`, `minSize`, `maxSize`, `createdAfter`, and `createdBefore` into parameterized `CriteriaBuilder` predicates, always anchored to `user_id`.
   - Passes `Pageable` directly to `userFileRepository.findAll(spec, pageable)` so sorting and `LIMIT/OFFSET` happen in PostgreSQL.
3. **Async Audit Service** — `filevault/src/main/java/com/filevault/modules/audit/service/AuditService.java` (`L51–L82`):
   - `logEvent(...)` is annotated with `@Async` and wraps `auditLogRepository.save(auditLog)` in a `try/catch` so audit persistence errors never propagate or crash caller workflows.
   - Exposes newest-first paginated read methods (`getAllLogs`, `getUserLogs`, `getFileLogs`).

---

## Mechanisms, Trade-Offs & Boundaries

- **Important Current Codebase Boundary (Be Accurate in Interviews!)**:
  - `AuditService` (`@Async`) and `audit_logs` are implemented and queryable, **however**:
    1. `FilevaultApplication.java` (`L27–L29`) does **not** currently declare `@EnableAsync` (without it, Spring invokes `@Async` methods synchronously on the request thread).
    2. `AuditService` is not yet injected/called from `AuthService`, `FileService`, or `ShareService` (`IDEA #12` tracks wiring those callers + adding `@EnableAsync`).
  - Stating this accurately in an interview shows real codebase mastery rather than guessing!

---

## What You Must Understand
- Why Flyway versioned migrations are safer than `spring.jpa.hibernate.ddl-auto=update` in production.
- Why `audit_logs.file_id` intentionally avoids a `REFERENCES user_files(id)` foreign key.
- Why `@Async` requires `@EnableAsync` on a `@Configuration` / `@SpringBootApplication` class to run on a separate thread pool.

## What You Must Remember
- `UserFileSpecification` + `Pageable` = parameterized SQL + DB-level pagination.
- `audit_logs`: `user_id` (`ON DELETE SET NULL`), `file_id` (no FK so history survives deletion).
- **Interview Q&A**: Review [Q7](../filevault/interview-qa.md#q7-how-do-dynamic-search-and-async-audit-logging-work).
