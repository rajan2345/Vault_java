# Spring Boot Through Building: Beginner's Comprehensive Project Guide (Part 5)

> ⚠️ **CRITICAL AGENT OPERATING DIRECTIVE**:
> - **DO NOT WRITE/CREATE/EDIT APPLICATION CODE FILES IN THE WORKSPACE.**
> - All application code, configuration snippets, SQL, and commands **MUST BE PROVIDED IN THE CHAT WINDOW ONLY** for manual review and insertion by the user.
> - The agent is strictly permitted to edit **ONLY** tracking and notes files: `ERROR_TRACKER.md`, `MISC.md` / `MISC_1.md`, `NOTES.md`, and active sequential notes files (currently **`NOTES_4.md`**), `PRODUCTION_SETUP_GUIDE.md`, `PROGRESS_TRACKER.md`, `PROJECT_BLUEPRINT_AND_CONCEPTS.md`, and `GEMINI.md`.
> - Do not run execution/build commands autonomously.

> 📌 *Note: This document is the active continuation of [NOTES_3.md](file:///home/rzn/Projects/filevault_java/NOTES_3.md), [NOTES_2.md](file:///home/rzn/Projects/filevault_java/NOTES_2.md), [NOTES_1.md](file:///home/rzn/Projects/filevault_java/NOTES_1.md), and [NOTES.md](file:///home/rzn/Projects/filevault_java/NOTES.md). It covers Phase 5 (Core File Vault & Deduplication Engine) from Step 39 onwards.*

---

## 🚦 Where We Are & What Comes Next

- **Completed**:
  - [x] Phase 1: Steps 1–4 (Build, Docker PostgreSQL, application.yaml, Flyway Schema)
  - [x] Phase 2: Steps 5–15 (Common Foundation, DTOs, Custom Exceptions, ExceptionHandler, HashUtils, MimeTypeDetector)
  - [x] Phase 3: Steps 16–23 (OpenAPI, StorageProperties, JwtTokenProvider, JwtAuthenticationFilter, CustomUserDetailsService, SecurityConfig, RateLimitService, RateLimitFilter)
  - [x] Phase 4: Steps 24–33 (User & Auth Domain: Role, User, UserRepository, DTOs, AuthService, AuthController — 100% Complete!)
  - [x] Step 34: `FileContent.java` (Physical CAS file content entity)
  - [x] Step 35: `FileVisibility.java` (File visibility access control enum)
  - [x] Step 36: `Folder.java` (Hierarchical folder organization entity)
  - [x] Step 37: `UserFile.java` (Logical file metadata entity)
  - [x] Step 38: `FileContentRepository.java` (Physical CAS content queries by hash)
  - [x] Step 39: `UserFileRepository.java` (User file queries, folder contents, and quota calculations)
  - [x] Step 40: `UserFileSpecification.java` (Dynamic JPA Criteria for multi-attribute search)
  - [x] Step 41: `FolderRepository.java` (Folder hierarchy queries)
  - [x] Step 42: `StorageService.java` (Disk file read/write abstraction interface)
  - [x] Step 43: `LocalStorageServiceImpl.java` (Local disk CAS storage implementation)
- **Currently Implementing (Phase 5: Core File Vault & Deduplication Engine)**:
  - [ ] Step 44: `FileResponse.java` (Detailed file metadata DTO)
- **Next Steps**:
  - Steps 45–47: `FileSearchCriteria.java`, `UploadResponse.java`, `CreateFolderRequest.java`
  - Step 48: `FileService.java` (Core vault logic: dedup, upload, delete, stats)
  - Step 49: `FileController.java` (File REST endpoints)

---

## 💡 Core Concept: Security Boundaries & Logical Quota Queries (`UserFileRepository`)

### 1. Enforcing Multi-Tenant Security Boundaries (Preventing IDOR Attacks)

In web security, the #1 API vulnerability is **IDOR (Insecure Direct Object Reference)**:
- An attacker discovers Alice's file UUID: `9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d`.
- The attacker sends an HTTP request: `GET /api/v1/files/9b1deb4d...`.
- If the backend writes: `userFileRepository.findById(fileId)`, the database returns Alice's file, and the attacker downloads it!
- **How We Solve It**:
  In `UserFileRepository`, lookups **always bundle the authenticated user's ID**:
  ```java
  Optional<UserFile> findByIdAndUserId(UUID id, UUID userId);
  ```
  PostgreSQL enforces: `WHERE id = ? AND user_id = ?`. If Bob tries to request Alice's file UUID, the query returns empty, completely neutralizing unauthorized data leakage!

---

### 2. What is `JpaSpecificationExecutor<UserFile>`?

In `UserFileRepository`, we extend **two** interfaces:
```java
public interface UserFileRepository extends JpaRepository<UserFile, UUID>, JpaSpecificationExecutor<UserFile>
```

#### Why do we add `JpaSpecificationExecutor`?
- Standard `JpaRepository` only supports fixed method names (like `findByFilename`).
- In Step 40, we will build **Dynamic Search & Filtering**:
  - Users want to search: *"Find files where size > 1MB AND actualMimeType is 'image/jpeg' AND filename contains 'vacation' AND created after 2026-01-01"*.
  - Any combination of search filters can be provided or omitted!
- `JpaSpecificationExecutor` gives the repository a powerful method:
  `Page<UserFile> findAll(Specification<UserFile> spec, Pageable pageable);`
  This allows Spring Data JPA to dynamically assemble type-safe SQL `WHERE` clauses at runtime using the JPA Criteria API!

---

### 3. Calculating Cumulative User Quota Consumption

When Alice wants to upload a 5 MB file:
- How do we know if she has enough storage space left in her 10 MB quota?
- We run an aggregate query in `UserFileRepository`:
  ```java
  @Query("SELECT COALESCE(SUM(uf.fileSizeBytes), 0L) FROM UserFile uf WHERE uf.user.id = :userId")
  Long sumFileSizeBytesByUserId(@Param("userId") UUID userId);
  ```
- If `currentUsed + newFileSize > quotaBytes`, we throw `StorageQuotaExceededException` (400 Bad Request) before saving a single byte!

---

## 📁 File 39: `filevault/src/main/java/com/filevault/modules/file/repository/UserFileRepository.java`

### What is this file?
The Spring Data JPA repository for the `UserFile` logical metadata entity. Enforces user security boundaries, navigates folder hierarchies, calculates storage consumption, and supports dynamic JPA Criteria filtering.

### Line-by-Line Breakdown:

#### Interface Declaration:
- `public interface UserFileRepository extends JpaRepository<UserFile, UUID>, JpaSpecificationExecutor<UserFile>`:
  - Extends standard CRUD (`JpaRepository`) and dynamic query execution (`JpaSpecificationExecutor`).
- `@Repository`: Registers as a Spring repository bean.

#### Key Methods:

1. **`Optional<UserFile> findByIdAndUserId(UUID id, UUID userId)`**:
   - Primary single-file lookup enforcing tenant isolation. Guarantees a user cannot access another user's file.

2. **`List<UserFile> findByUserIdAndFolderId(UUID userId, UUID folderId)`**:
   - Lists all files residing inside a specific nested folder for that user.

3. **`List<UserFile> findByUserIdAndFolderIsNull(UUID userId)`**:
   - Lists all files residing in the root directory (where `folder_id IS NULL`) for that user.

4. **`boolean existsByUserIdAndFolderIdAndFilename(UUID userId, UUID folderId, String filename)`**:
   - Prevents duplicate filenames inside the same folder for the same user.

5. **`boolean existsByUserIdAndFolderIsNullAndFilename(UUID userId, String filename)`**:
   - Prevents duplicate filenames in the root directory for the same user.

6. **`List<UserFile> findByContentId(UUID contentId)`**:
   - Queries all user files pointing to a physical `FileContent` blob. Used to verify active CAS references.

7. **`Long sumFileSizeBytesByUserId(@Param("userId") UUID userId)`**:
   - Sums `fileSizeBytes` across all files owned by a user to enforce quota limits. Uses `COALESCE(..., 0L)` for safe empty-table handling.

8. **`long countByUserId(UUID userId)`**:
   - Returns the total count of files uploaded by a user.

---

## 💡 Core Concept: Dynamic Multi-Attribute Search (`UserFileSpecification`)

### 1. The Problem: Why Fixed Repository Methods Explode!

Suppose a user wants to search their vault with **5 optional filters**:
1. `filename` (e.g. `"report"`)
2. `mimeType` (e.g. `"application/pdf"`)
3. `visibility` (e.g. `PRIVATE`)
4. `minSize` / `maxSize` (e.g. between 1 MB and 10 MB)
5. `createdAfter` / `createdBefore` (date range)

In a real search bar, the user can provide **any combination** of those filters (maybe only `filename`, maybe `mimeType + minSize`, maybe all 5, or none at all!).
If you tried to write fixed Spring Data method names for every possible combination of 5 filters, you would need **$2^5 = 32$ separate repository methods**! That is impossible to maintain.

---

### 2. The Solution: JPA Criteria API & `Specification<T>` (The Custom Sandwich Builder)

#### The Real-World Analogy: Ordering at Subway
Instead of memorizing 32 pre-made sandwiches on a menu:
- You start with an empty bread base (`List<Predicate> predicates = new ArrayList<>()`).
- If the customer wants lettuce (`if (filename != null)`), add lettuce (`predicates.add(...)`).
- If the customer wants tomatoes (`if (mimeType != null)`), add tomatoes (`predicates.add(...)`).
- If they don't want onions (`if (minSize == null)`), simply skip it!
- At the end, wrap all chosen ingredients together with `AND` (`cb.and(...)`)!

```text
┌─────────────────────────────────────────────────────────────────────────┐
│             HOW JPA SPECIFICATION BUILDS DYNAMIC SQL                    │
├─────────────────────────────────────────────────────────────────────────┤
│ Java Parameter      │ If Not Null, Adds SQL Condition:                  │
├─────────────────────┼───────────────────────────────────────────────────┤
│ userId              │ AND user_id = ?                                   │
│ filename = "tax"    │ AND LOWER(filename) LIKE '%tax%'                  │
│ mimeType = "image/" │ AND LOWER(actual_mime_type) LIKE 'image/%'        │
│ visibility = PUBLIC │ AND visibility = 'PUBLIC'                         │
│ minSize = 1024      │ AND file_size_bytes >= 1024                       │
└─────────────────────┴───────────────────────────────────────────────────┘
```

---

### 3. Understanding `(root, query, cb)` in Plain English

When you write:
```java
return (root, query, cb) -> { ... };
```
Spring Data JPA passes you **3 helper objects** to construct the SQL `WHERE` clause safely in Java:

| Parameter | Full Type | Plain-English Meaning |
| :--- | :--- | :--- |
| **`root`** | `Root<UserFile>` | Represents the **database table** (`user_files`). Used to pick columns: `root.get("filename")`, `root.get("user").get("id")`. |
| **`query`** | `CriteriaQuery<?>` | Represents the overall `SELECT` query itself (used for sorting, `DISTINCT`, or subqueries — rarely touched directly). |
| **`cb`** | `CriteriaBuilder` | The **SQL Operator Factory**. Provides type-safe methods for SQL operators: `cb.equal(...)`, `cb.like(...)`, `cb.greaterThanOrEqualTo(...)`, `cb.and(...)`. |
| **`Predicate`** | `jakarta.persistence.criteria.Predicate` | Represents **one single condition** inside a `WHERE` clause (e.g. `filename LIKE '%tax%'`). |

And at the end:
```java
return cb.and(predicates.toArray(new Predicate[0]));
```
`predicates.toArray(new Predicate[0])` simply converts our `List<Predicate>` into a standard Java array `Predicate[]`, and `cb.and(...)` joins every condition with SQL `AND`!

---

## 📁 File 40: `filevault/src/main/java/com/filevault/modules/file/repository/UserFileSpecification.java`

### What is this file?
A stateless utility class using the JPA Criteria API (`Specification<UserFile>`) to dynamically construct type-safe SQL `WHERE` clauses for multi-criteria file search and filtering.

### Line-by-Line Breakdown:

- **`public final class UserFileSpecification`**: Marked `final` with a `private` constructor because it only holds static factory methods and should never be instantiated.
- **`withFilters(...)`**: Accepts `userId` plus 8 optional filter parameters (`filename`, `mimeType`, `visibility`, `folderId`, `minSize`, `maxSize`, `createdAfter`, `createdBefore`).
- **Null/Blank Guards**: Each `if` block checks whether that filter was actually provided before adding its `Predicate` to the list.
- **Case-Insensitive Search**: Uses `cb.lower(...)` combined with `.toLowerCase()` so searching `"Resume"` matches `"my_resume.pdf"`.
- **MIME Prefix Matching**: `mimeType + "%"` allows filtering by an exact type (`"application/pdf"`) OR a broad category (`"image/"`).

---

## 💡 Core Concept: Querying Hierarchical Folder Trees (`FolderRepository`)

### 1. Navigating the Adjacency List Tree

Remember how `Folder.java` stores directory trees using a self-referencing `parent` field (`parent_id` in PostgreSQL):
- **Root Folders** (`parent IS NULL`): Top-level folders like `/Documents`, `/Photos`.
- **Subfolders** (`parent_id = <uuid>`): Nested folders inside another folder, like `/Documents/2026`.

In `FolderRepository`, we provide clean derived queries for both levels, sorted alphabetically (`OrderByNameAsc`) so the UI always displays folders in A-to-Z order:
1. `findByUserIdAndParentIsNullOrderByNameAsc(UUID userId)` $\rightarrow$ `WHERE user_id = ? AND parent_id IS NULL ORDER BY name ASC`
2. `findByUserIdAndParentIdOrderByNameAsc(UUID userId, UUID parentId)` $\rightarrow$ `WHERE user_id = ? AND parent_id = ? ORDER BY name ASC`

### 2. Enforcing Unique Sibling Folder Names Before Insert

In `V1__initial_schema.sql`, we created the constraint `uq_folders_user_parent_name`. Before creating or renaming a folder, `FileService` calls:
- `existsByUserIdAndParentIsNullAndName(userId, name)` (for root folders)
- `existsByUserIdAndParentIdAndName(userId, parentId, name)` (for nested subfolders)

Checking this in Java first lets us return a clean, user-friendly `409 Conflict` (`"Folder 'Photos' already exists"`) instead of letting PostgreSQL throw a raw SQL constraint violation error!

---

## 📁 File 41: `filevault/src/main/java/com/filevault/modules/file/repository/FolderRepository.java`

### What is this file?
The Spring Data JPA repository for the `Folder` entity. Handles tenant-isolated folder lookups, sorted directory listings, duplicate sibling name checks, and full user folder retrieval.

### Line-by-Line Breakdown:

1. **`findByIdAndUserId(UUID id, UUID userId)`**:
   - Fetches a folder only if it belongs to the authenticated user (prevents IDOR attacks).
2. **`findByUserIdAndParentIsNullOrderByNameAsc(UUID userId)`**:
   - Returns all root-level folders for a user, sorted alphabetically A–Z.
3. **`findByUserIdAndParentIdOrderByNameAsc(UUID userId, UUID parentId)`**:
   - Returns all direct child subfolders inside a given parent folder, sorted alphabetically A–Z.
4. **`existsByUserIdAndParentIsNullAndName(UUID userId, String name)`**:
   - Checks if a root-level folder with the same name already exists for this user.
5. **`existsByUserIdAndParentIdAndName(UUID userId, UUID parentId, String name)`**:
   - Checks if a sibling folder with the same name already exists inside the target parent folder.
6. **`findByUserId(UUID userId)`**:
   - Retrieves all folders owned by a user (useful for building a full folder tree or computing user statistics).

---

## 💡 Core Concept: Interface Abstraction & Dependency Inversion (`StorageService`)

### 1. The Real-World Analogy: The Universal Electrical Plug

Think of the wall socket in your house:
- Your laptop charger does not care whether the electricity comes from a **solar panel**, a **wind turbine**, or a **coal power plant**.
- It only cares about the **Standard Interface** (the 3-pin wall socket).
- In software engineering, **`StorageService`** is that universal socket:
  - `FileService` (your core business logic) only talks to the `StorageService` interface (`store`, `loadAsResource`, `delete`, `exists`).
  - Today, **`LocalStorageServiceImpl`** plugs into it to save files on your local Linux hard drive (`./storage`).
  - Tomorrow, if you deploy to AWS, you can write **`S3StorageServiceImpl`** and plug it in—**without changing a single line of `FileService.java`!**

```text
                  [ FileService ] (Business Logic)
                         │
            depends ONLY on the Interface
                         ▼
             <<interface>> StorageService
              (store, loadAsResource, delete)
                         ▲
         ┌───────────────┴───────────────┐
         │                               │
 [LocalStorageServiceImpl]      [S3StorageServiceImpl (Future)]
  Saves to ./storage/ab/cd/...   Saves to AWS S3 Bucket
```

---

### 2. Why Return Spring's `Resource` for Downloads?

In `loadAsResource(String storagePath)`, we return `org.springframework.core.io.Resource` instead of `byte[]`:
- **`byte[]` (Dangerous for Large Files)**: Loads the entire 50 MB (or 2 GB) file into JVM RAM at once! If 20 users download a 50 MB file at the same time, your server runs out of RAM (`OutOfMemoryError`) and crashes.
- **`Resource` (Streaming)**: Streams the file in tiny chunks (e.g., 8 KB at a time) straight from the hard disk to the HTTP response socket, keeping RAM usage flat!

---

## 📁 File 42: `filevault/src/main/java/com/filevault/modules/file/service/StorageService.java`

### What is this file?
A Java interface defining the storage contract for persisting, retrieving, checking, and deleting physical CAS file blobs independently of the underlying storage medium.

### Line-by-Line Breakdown:

1. **`String store(InputStream inputStream, String sha256Hash)`**:
   - Accepts a binary stream and its pre-computed SHA-256 hash, persists the physical blob, and returns the relative storage path.
2. **`Resource loadAsResource(String storagePath)`**:
   - Opens a streamable `Resource` handle pointing to the physical blob for zero-RAM-bloat downloads.
3. **`void delete(String storagePath)`**:
   - Removes the physical blob from storage (called only when `referenceCount` drops to 0).
4. **`boolean exists(String storagePath)`**:
   - Verifies whether the physical file actually exists at the given storage path.

---

## 💡 Core Concept: CAS Directory Sharding & Path Traversal Defense (`LocalStorageServiceImpl`)

### 1. Why 2-Level Directory Sharding (`ab/cd/abcdef...`)?

Imagine storing 1,000,000 files inside a single flat folder `./storage/`:
- Operating system directory lookups (`ls`, `open()`, `stat()`) slow down dramatically when one directory contains hundreds of thousands of entries.
- **The Solution (Git-style CAS Sharding)**:
  We take the first 2 characters and next 2 characters of the 64-char SHA-256 hash to build a 2-level directory tree:
  ```text
  Hash: "a94a8fe5ccb19ba61c4c0873d391e987..."
  Path: ./storage/a9/4a/a94a8fe5ccb19ba61c4c0873d391e987...
  ```
  Since each hex pair has $16 \times 16 = 256$ possibilities, files are evenly distributed across $256 \times 256 = 65,536$ subdirectories! (This is the exact technique **Git** uses inside `.git/objects/`!)

---

### 2. Defending Against Path Traversal Attacks (`../../etc/passwd`)

A classic security vulnerability is **Path Traversal**:
- If a caller passes `storagePath = "../../etc/passwd"`, naive path joining (`rootLocation.resolve(storagePath)`) escapes outside `./storage/` and reads or deletes sensitive OS files!
- **Our Defense**:
  Every single path resolution passes through `resolveSafePath(String storagePath)`:
  ```java
  Path resolved = rootLocation.resolve(storagePath).normalize();
  if (!resolved.startsWith(rootLocation)) {
      throw new InvalidFileException("Cannot access file outside storage directory");
  }
  ```
  `.normalize()` collapses all `..` segments first, and `.startsWith(rootLocation)` mathematically guarantees the final path stays locked inside `./storage/`.

---

## 📁 File 43: `filevault/src/main/java/com/filevault/modules/file/service/LocalStorageServiceImpl.java`

### What is this file?
The concrete local-filesystem implementation of `StorageService`. Handles CAS directory sharding, idempotent binary stream writes, path-traversal protection, streamable `Resource` loading, and physical blob deletion.

### Line-by-Line Breakdown:

1. **Constructor Initialization**:
   - Reads `uploadDir` from `StorageProperties`, resolves it to an absolute normalized `Path` (`rootLocation`), and calls `Files.createDirectories(rootLocation)` so the storage folder exists on startup.
2. **`store(InputStream inputStream, String sha256Hash)`**:
   - Extracts `sha256Hash.substring(0, 2)` and `substring(2, 4)` to build the relative path `xx/yy/<hash>`.
   - Creates parent subdirectories if missing.
   - If the blob does not already exist on disk (`!Files.exists(targetPath)`), copies the `InputStream` to disk.
3. **`loadAsResource(String storagePath)`**:
   - Validates path safety via `resolveSafePath`, wraps the `Path` URI in `UrlResource`, and verifies `exists() && isReadable()`.
4. **`delete(String storagePath)`**:
   - Validates path safety and calls `Files.deleteIfExists(targetPath)`.
5. **`exists(String storagePath)`**:
   - Validates path safety and returns `Files.exists(targetPath)`.

---

## 💡 Core Concept: Why Build File DTOs Before `FileService`?

In our project, every step must compile cleanly with `./mvnw clean compile`.
Because `FileService.java` returns `FileResponse` and `UploadResponse` and accepts `FileSearchCriteria` and `CreateFolderRequest`, building those 4 lightweight DTOs **right before** `FileService.java` guarantees zero *"cannot find symbol"* compilation errors!

---

## 📁 File 44: `filevault/src/main/java/com/filevault/modules/file/dto/FileResponse.java`

### What is this file?
A sanitized Data Transfer Object (DTO) representing a `UserFile` for JSON API responses (file listings, search results, and file detail views).

### Line-by-Line Breakdown:

1. **Class Annotations (`@Getter`, `@Builder`, `@AllArgsConstructor`)**:
   - Exposes public getters for Jackson JSON serialization and a clean Builder for construction.
2. **Flattened Fields**:
   - Pulls `sha256Hash` safely from `userFile.getContent().getSha256Hash()`.
   - Safely handles nullable `folder`: if `userFile.getFolder() != null`, extracts `folderId` and `folderName`; otherwise sets both to `null` (root directory).
   - Never exposes internal JPA entity references (`User`, `FileContent`, `Folder`) directly, preventing lazy-loading errors and infinite JSON recursion.
3. **Static Factory Method (`fromEntity(UserFile userFile)`)**:
   - Cleanly converts a `UserFile` entity into a safe `FileResponse` DTO in one line.





