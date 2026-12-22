# C08: CAS Upload Concurrency Race Protection & `Idempotency-Key`

> **Course Type**: Core
> **Navigation**: [Back to Study Guide](../filevault/guide.md) | Prerequisites: [C01](./C01-cas-deduplication.md) | Next: Back to [Study Guide](../filevault/guide.md)
> **Maps To**: B8 | [Q14–Q16 in Interview Q&A](../filevault/interview-qa.md#q14-why-use-postgresql-insert--on-conflict-do-update-instead-of-java-synchronized)

---

## Lesson Focus
Understand how Secure File Vault eliminates **concurrent identical upload crashes**, **read-modify-write lost updates** on `reference_count`, **delete-vs-upload race conditions**, and **flaky network retry duplicates** across horizontal app instances.

---

## Call Chain & Responsibilities

```text
POST /api/v1/files/upload  [Optional Header: Idempotency-Key: <key>]
  └── FileController.uploadFile() -> FileService.uploadFile(..., idempotencyKey)
        ├── 0. Check IdempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId, normalizedKey)
        │      └── HIT -> Return original UploadResponse immediately (0 disk writes, 0 quota!)
        ├── 1–3. Quota check + folder/filename check + Tika MIME + SHA-256 hash
        ├── 4. FileContentRepository.upsertAndReturnRefCount(...)
        │      ├── PostgreSQL INSERT ... ON CONFLICT (sha256_hash) DO UPDATE ... RETURNING reference_count
        │      ├── returns 1  -> deduplicated = false -> storageService.store() writes blob
        │      └── returns >1 -> deduplicated = true  -> skip disk write!
        └── 5–6. Save UserFile + debit quota + save IdempotencyKey (same @Transactional!)

DELETE /api/v1/files/{id}
  └── FileService.deleteFile()
        ├── FileContentRepository.findByIdForUpdate(contentId)  [SELECT ... FOR UPDATE row lock!]
        ├── userFileRepository.delete() + flush()               [satisfies ON DELETE RESTRICT]
        └── decrementRefCount() -> purge physical blob only if referenceCount == 0
```

---

## Source Code Walkthrough

1. **Idempotency Schema** — `filevault/src/main/resources/db/migration/V3__add_idempotency_keys.sql` (`L7–L18`):
   - `UNIQUE (user_id, idempotency_key)` prevents concurrent duplicate retries from both creating files and isolates keys per user.
   - `file_id REFERENCES user_files(id) ON DELETE CASCADE` cleans up keys automatically if the user deletes the file.
2. **Entity & Derived Lookup** — `IdempotencyKey.java` & `IdempotencyKeyRepository.java`:
   - Stores `user`, `idempotencyKey`, `file`, and `deduplicated` so retries reconstruct the exact original `UploadResponse`.
3. **Atomic PostgreSQL `UPSERT` & Pessimistic Lock** — `FileContentRepository.java`:
   - `upsertAndReturnRefCount(...)` (`nativeQuery = true`): Uses `ON CONFLICT (sha256_hash) DO UPDATE SET reference_count = file_contents.reference_count + 1 RETURNING reference_count`.
   - `findByIdForUpdate(...)`: Uses `@Lock(LockModeType.PESSIMISTIC_WRITE)` (`SELECT ... FOR UPDATE`) to serialize deletes and uploads on the *same* content row.
4. **Service & Controller Wiring** — `FileService.java` (`L119–L285`, `L384–L420`) & `FileController.java` (`L87–L98`):
   - Trims `idempotencyKey` consistently (`normalizedKey`) on both lookup (`L154`) and insert (`L270`).
   - Preserves backward-compatible 3-arg `uploadFile(username, file, folderId)` delegating to `uploadFile(..., null)`.

---

## Mechanisms, Trade-Offs & Boundaries

- **Why `upsertAndReturnRefCount` runs *before* `storageService.store`**: If Thread A and Thread B upload the exact same brand-new hash at the same millisecond, Thread A acquires the unique-index lock (`refCount = 1`) and writes to disk while PostgreSQL pauses Thread B on the uncommitted `sha256_hash` conflict. Once Thread A commits, Thread B receives `refCount = 2` and skips disk I/O safely! If Thread A's disk write throws, `@Transactional` rolls back the `INSERT`.
- **Why `Idempotency-Key` is on `POST /upload`, not `DELETE /files/{id}`**: `DELETE` targets one exact `UUID` and is naturally idempotent; concurrent `DELETE`s on the same `fileId` fail cleanly on the second thread via Hibernate `StaleObjectStateException` (`0` rows affected on `flush()`), preventing double quota refunds.

---

## What You Must Understand
- Why JVM `synchronized` fails behind a load balancer while PostgreSQL `ON CONFLICT DO UPDATE` stays atomic across all nodes.
- How `SELECT ... FOR UPDATE` locks only the matching `file_contents` row without blocking uploads of unrelated files.

## What You Must Remember
- `upsertAndReturnRefCount == 1` $\rightarrow$ new blob (`store()` needed); `> 1` $\rightarrow$ CAS hit.
- Always normalize `Idempotency-Key` identically on read and write.
- **Interview Q&A**: Review [Q14–Q16](../filevault/interview-qa.md#q14-why-use-postgresql-insert--on-conflict-do-update-instead-of-java-synchronized).
