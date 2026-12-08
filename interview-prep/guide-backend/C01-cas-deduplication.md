# C01: CAS Deduplication & Reference-Counted Garbage Collection

> **Course Type**: Core
> **Navigation**: [Back to Study Guide](../filevault/guide.md) | Prerequisites: None | Next: [C02 Tika MIME Validation](./C02-tika-mime-validation.md)
> **Maps To**: B1 | [Q1 & Q2 in Interview Q&A](../filevault/interview-qa.md#q1-why-separate-user_files-and-file_contents-in-cas)

---

## Lesson Focus
Understand how Secure File Vault decouples **logical user files** (`user_files`) from **physical deduplicated blobs** (`file_contents`), how 2-level hash sharding prevents directory bottlenecks, and why `ON DELETE RESTRICT` + `flush()` + `reference_count == 0` guarantees safe deletion without dangling pointers.

---

## Call Chain & Responsibilities

```text
FileController.uploadFile()
  └── FileService.uploadFile() [@Transactional]
        ├── 1. Path traversal check (StringUtils.cleanPath, reject "..")
        ├── 2. Quota check (usedStorageBytes + fileSize <= storageQuotaBytes)
        ├── 3. MimeTypeDetector.detectMimeType() + HashUtils.calculateSha256()
        ├── 4. fileContentRepository.findBySha256Hash(sha256Hash)
        │      ├── HIT  -> content.incrementRefCount() (0 bytes written to disk!)
        │      └── MISS -> LocalStorageServiceImpl.store(stream, sha256Hash)
        │                  -> insert FileContent(referenceCount = 1)
        └── 5. Save UserFile + debit user.usedStorageBytes
```

---

## Source Code Walkthrough

1. **Schema Split & Foreign Key Safety** — `filevault/src/main/resources/db/migration/V1__initial_schema.sql` (`L51–L91`):
   - `file_contents` (`L51–L62`): Stores `sha256_hash VARCHAR(64) NOT NULL UNIQUE` with `idx_file_contents_hash`, `storage_path`, and `reference_count INT NOT NULL DEFAULT 1 CHECK (reference_count >= 0)`.
   - `user_files` (`L69–L84`): Stores `user_id`, `content_id REFERENCES file_contents(id) ON DELETE RESTRICT`, `filename`, `folder_id`, `visibility`.
   - **Why `ON DELETE RESTRICT` matters**: PostgreSQL physically forbids deleting a `file_contents` row while any `user_files` row still points to it.

2. **Upload Deduplication** — `filevault/src/main/java/com/filevault/modules/file/service/FileService.java` (`uploadFile`, `L116–L212`):
   - On `existingContent.isPresent()` (`L164–L171`), `content.incrementRefCount()` runs and disk storage is skipped.
   - On miss (`L172–L190`), `storageService.store(storeStream, sha256Hash)` persists the bytes first, then saves `FileContent` with `referenceCount(1)`.
   - Regardless of hit/miss, `user.setUsedStorageBytes(user.getUsedStorageBytes() + fileSize)` (`L206`) charges logical quota.

3. **2-Level Sharded Disk Storage** — `filevault/src/main/java/com/filevault/modules/file/service/LocalStorageServiceImpl.java` (`store`, `L75–L104`):
   - Splits the 64-char hex digest into `subDir1 = sha256Hash.substring(0, 2)` and `subDir2 = sha256Hash.substring(2, 4)` $\rightarrow$ `ab/cd/<sha256Hash>`.
   - `resolveSafePath(...)` normalizes and checks `.startsWith(rootLocation)` to block directory traversal.

4. **Safe Reference-Counted Deletion** — `FileService.java` (`deleteFile`, `L310–L340`):
   - Deletes `userFile` and immediately calls `userFileRepository.flush()` (`L320–L321`) so PostgreSQL executes the child `DELETE` before checking `ON DELETE RESTRICT`.
   - Refunds `usedStorageBytes` (`L324`), decrements `referenceCount` (`L329`), and **only** deletes `file_contents` + calls `storageService.delete(storagePath)` when `content.getReferenceCount() == 0` (`L330–L334`).

---

## Mechanisms, Trade-Offs & Boundaries

> **Interactive Visual**: Open [C01 Interactive Explainer: CAS Dedup & RefCount](./topics/C01-cas-deduplication.html) in your browser to step through Alice & Bob uploading identical files, deleting in either order, and inspecting why `reference_count` protects shared blobs.

- **Trade-off — Charging quota on dedup hits**: Charging logical quota prevents side-channel probing (*"Did someone else already upload this file?"*) and prevents unlimited free metadata spam.
- **Boundary — Concurrent identical uploads**: Two simultaneous uploads of the *same* brand-new hash can both see `findBySha256Hash` return empty and race on `INSERT`. The `UNIQUE` constraint on `sha256_hash` prevents corruption, but the second thread currently throws `DataIntegrityViolationException` instead of retrying the lookup.
- **Boundary — Cross-store atomicity**: `LocalStorageServiceImpl.delete` runs inside the DB transaction. On a local filesystem, if DB commit fails after `Files.deleteIfExists`, the blob could be lost; production cloud setups defer physical deletion to an async garbage collector.

---

## What You Must Understand
- Why splitting `file_contents` and `user_files` lets two users have independent filenames, folders, and visibility while sharing one physical blob.
- Why `userFileRepository.flush()` is mandatory before `fileContentRepository.delete(content)` when `ON DELETE RESTRICT` is enabled.
- Why 2-level hex sharding (`ab/cd/<hash>`) avoids putting millions of files in a single OS directory.

## What You Must Remember
- **2 tables**: `file_contents` (physical, `sha256_hash` UNIQUE, `reference_count`) vs `user_files` (logical, `ON DELETE RESTRICT`).
- **Delete rule**: Delete `user_files` $\rightarrow$ `flush()` $\rightarrow$ refund quota $\rightarrow$ decrement `reference_count` $\rightarrow$ unlink disk blob **only if `reference_count == 0`**.
- **Interview Q&A**: Review [Q1 & Q2](../filevault/interview-qa.md#q1-why-separate-user_files-and-file_contents-in-cas).
