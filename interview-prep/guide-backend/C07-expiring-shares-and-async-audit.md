# C07: Expiring Share Links (`V2` + `410 Gone`) & Live `@EnableAsync` Audit Trail

> **Course Type**: Core
> **Navigation**: [Back to Study Guide](../filevault/guide.md) | Prerequisites: [C04](./C04-stateless-jwt-rbac.md), [C05](./C05-async-audit-and-search.md) | Next: [C08 CAS Concurrency & Idempotency](./C08-cas-concurrency-and-idempotency.md)
> **Maps To**: B7 | [Q12–Q13 in Interview Q&A](../filevault/interview-qa.md#q12-why-add-v2__add_share_expiry-with-a-partial-index-and-return-410-gone)

---

## Lesson Focus
Understand how Flyway evolves live PostgreSQL schemas safely (`V2__add_share_expiry.sql` + partial index), why lazy read-time expiration with HTTP `410 Gone` beats cron-only cleanup, and why `@EnableAsync` is mandatory for Spring's AOP proxy to move `audit_logs` writes off `readOnly = true` HTTP threads.

---

## Call Chain & Responsibilities

```text
1. Owner grants time-limited share:
   POST /api/v1/shares/{fileId}  { targetUsername: "bob", permission: "READ", expiresAt: "..." }
     └── @Future validates expiresAt > now (else 400 Bad Request)
     └── ShareService.shareWithUser() saves FileShare.expiresAt
     └── AuditService.logEvent("FILE_SHARE") -> @EnableAsync AOP Proxy -> background ThreadPool!

2. Bob accesses shared file:
   GET /api/v1/shares/{fileId}/preview  (or /download)
     └── ShareService checks share.isExpired() (expiresAt != null && Instant.now().isAfter(expiresAt))
           ├── Expired     -> 410 Gone ("This share link has expired")
           └── Not expired -> streams file + AuditService.logEvent("FILE_PREVIEW") on background thread!
```

---

## Source Code Walkthrough

1. **Flyway Evolution & Partial Index** — `filevault/src/main/resources/db/migration/V2__add_share_expiry.sql` (`L7–L15`):
   - `ALTER TABLE file_shares ADD COLUMN expires_at TIMESTAMP WITH TIME ZONE;` (nullable so existing shares stay permanent; `WITH TIME ZONE` aligns with UTC `Instant`).
   - `CREATE INDEX idx_file_shares_expires_at ON file_shares (expires_at) WHERE expires_at IS NOT NULL;` — PostgreSQL **partial index** omitting permanent (`NULL`) rows.
2. **Entity & Validation** — `FileShare.java` (`L109–L120`) & `ShareRequest.java` (`L49–L50`):
   - `FileShare.isExpired()` centralizes `expiresAt != null && Instant.now().isAfter(expiresAt)`.
   - `@Future` on `ShareRequest.expiresAt` allows `null` (permanent) while rejecting past timestamps (`400 Bad Request`).
3. **Enabling Spring AOP Async Execution** — `FilevaultApplication.java`:
   - `@EnableAsync` triggers Spring to wrap `AuditService` in a dynamic AOP proxy so `@Async` methods execute on a background `TaskExecutor` rather than Tomcat's request thread.
4. **Service Enforcement & Audit Wiring** — `ShareService.java` (`L237–L376`), `FileService.java`, & `AdminController.java` (`L140–L146`):
   - `ShareService.listSharedWithMe` filters `!share.isExpired()`; `downloadSharedFile` & `previewSharedFile` throw `HttpStatus.GONE` (`410`) when expired.
   - `AuditService.logEvent(...)` is wired into `ShareService` (`FILE_SHARE`, `FILE_SHARE_REVOKE`, `FILE_DOWNLOAD`, `FILE_PREVIEW`) and `FileService` (`FILE_UPLOAD`, `FILE_DELETE`).
   - `AdminController.getAuditLogs` exposes `GET /api/v1/admin/audit-logs` with `@PageableDefault(size = 20, sort = "timestamp", direction = Sort.Direction.DESC)`.

---

## Mechanisms, Trade-Offs & Boundaries

- **Why `@EnableAsync` matters for `@Transactional(readOnly = true)`**: `previewSharedFile` runs inside a PostgreSQL `readOnly = true` transaction, which forbids `INSERT`s. Because `@EnableAsync` moves `auditService.logEvent(...)` onto a separate thread (with its own `ThreadLocal` transaction), `auditLogRepository.save(...)` opens a fresh read-write transaction and succeeds cleanly!
- **Why `V2` instead of editing `V1`**: Flyway stores checksums of applied migrations in `flyway_schema_history`; editing `V1` causes startup checksum failure.

---

## What You Must Understand
- Why lazy read-time expiry checking gives exact-second enforcement without waiting for a cron tick.
- Why `auditService.logEvent` takes `UUID` / `String` values instead of JPA entities (`LazyInitializationException` across threads).

## What You Must Remember
- **Status code**: `410 Gone` (`HttpStatus.GONE`) for expired shares.
- **Partial index**: `WHERE expires_at IS NOT NULL` keeps the index compact.
- **Interview Q&A**: Review [Q12–Q13](../filevault/interview-qa.md#q12-why-add-v2__add_share_expiry-with-a-partial-index-and-return-410-gone).
