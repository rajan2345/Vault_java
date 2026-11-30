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
  - [x] Step 44: `FileResponse.java` (Detailed file metadata DTO)
  - [x] Step 45: `FileSearchCriteria.java` (Search & filter parameter DTO)
  - [x] Step 46: `UploadResponse.java` (Upload summary & deduplication notice DTO)
  - [x] Step 47: `CreateFolderRequest.java` (Folder creation request DTO)
  - [x] Step 48: `FileService.java` (Core vault logic: dedup, upload, delete, stats)
  - [x] Step 49: `FileController.java` (File management REST endpoints /api/v1/files — Phase 5 Complete!)
  - [x] Step 50: `FileShare.java` (Explicit user-to-user file share entity)
  - [x] Step 51: `FileShareRepository.java` (Share queries & revocation)
  - [x] Step 52: `ShareRequest.java` (Share file DTO)
  - [x] Step 53: `ShareService.java` (Public/private/user sharing & access control logic)
  - [x] Step 54: `ShareController.java` (Sharing REST endpoints /api/v1/shares — Phase 6 Complete!)
  - [x] Step 55: `AdminService.java` (System-wide analytics, quota management, & oversight)
- **Currently Implementing (Phase 7: Admin Panel & Audit Logging)**:
  - [ ] Step 56: `AdminController.java` (Admin REST endpoints /api/v1/admin)
- **Next Steps**:
  - Steps 57–59: `AuditLog.java`, `AuditLogRepository.java`, `AuditService.java`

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

---

## 💡 Core Concept: Query Parameter Binding (`FileSearchCriteria`)

### 1. Why Does `FileSearchCriteria` Have `@Setter` and `@NoArgsConstructor`?

Notice the difference between JSON request bodies and URL query parameters:
- **`POST /api/v1/auth/register` (`@RequestBody`)**: Sends a JSON body. Jackson can use `@AllArgsConstructor` or builders.
- **`GET /api/v1/files/search?filename=resume&mimeType=application/pdf&minSize=1024`**: Sends filters in the **URL query string** (no JSON body!).
  Spring MVC automatically binds URL query parameters into `FileSearchCriteria` by:
  1. Creating an empty object using the **no-arg constructor** (`@NoArgsConstructor`).
  2. Calling each **setter** (`setFilename("resume")`, `setMinSize(1024L)`) for whichever parameters the user supplied in the URL! Any omitted query parameters remain `null`, which `UserFileSpecification` safely skips!

---

## 📁 File 45: `filevault/src/main/java/com/filevault/modules/file/dto/FileSearchCriteria.java`

### What is this file?
An input DTO encapsulating optional multi-criteria search parameters passed from `FileController` to `FileService` and `UserFileSpecification`.

### Line-by-Line Breakdown:

- **`@Getter`, `@Setter`, `@NoArgsConstructor`, `@AllArgsConstructor`, `@Builder`**: Enables Spring MVC URL query-parameter binding and convenient programmatic construction in tests/services.
- **Fields**:
  - `filename`: Case-insensitive partial name match.
  - `mimeType`: Exact or prefix MIME type filter (e.g., `"image/"` or `"application/pdf"`).
  - `visibility`: Enum filter (`PRIVATE`, `PUBLIC`, `SHARED`).
  - `folderId`: Restrict search to a specific folder UUID.
  - `minSize` / `maxSize`: Size bounds in bytes (validated with `@Min(0)` so negative sizes are rejected cleanly).
  - `createdAfter` / `createdBefore`: ISO-8601 UTC timestamp range bounds.

---

## 💡 Core Concept: Communicating CAS Deduplication in the API (`UploadResponse`)

When a user uploads a file, our Content-Addressable Storage (CAS) engine checks whether an identical SHA-256 hash already exists:
- **If NO (Unique File)**: The bytes are written to disk (`deduplicated = false`, `bytesSaved = 0`).
- **If YES (Duplicate Content)**: Zero bytes are written to disk! We reuse the existing `FileContent` blob and increment `referenceCount` (`deduplicated = true`, `bytesSaved = fileSizeBytes`).

Returning `UploadResponse` gives the frontend and API consumers immediate visibility into whether deduplication occurred and how many disk bytes were saved!

---

## 📁 File 46: `filevault/src/main/java/com/filevault/modules/file/dto/UploadResponse.java`

### What is this file?
A response DTO returned upon file upload (`POST /api/v1/files/upload`), bundling the created `FileResponse` metadata alongside CAS deduplication metrics.

### Line-by-Line Breakdown:

- **Fields**:
  - `file`: Embedded `FileResponse` containing the new `UserFile` metadata.
  - `deduplicated`: Boolean flag indicating whether an existing physical CAS blob was reused.
  - `bytesSaved`: Physical disk bytes saved by deduplication (`fileSizeBytes` if deduplicated, `0L` otherwise).
  - `deduplicationNote`: Human-readable summary explaining whether a new blob was written or an existing blob was reused.
- **Static Factory Method `of(UserFile userFile, boolean deduplicated)`**:
  - Encapsulates `FileResponse.fromEntity(...)`, `bytesSaved` computation, and the descriptive notice in one clean call.

---

## 💡 Core Concept: Validating Folder Creation Inputs (`CreateFolderRequest`)

When a user creates a directory via `POST /api/v1/files/folders`, we validate the input at the API gate:
1. **`@NotBlank` + `@Size(min = 1, max = 255)`**: Rejects empty/whitespace names and names longer than the PostgreSQL `VARCHAR(255)` column limit.
2. **`@Pattern(regexp = "^[^/\\\\]+$")`**: Blocks forward slashes (`/`) and backslashes (`\`) inside folder names so nobody can sneak in path-like names such as `"../admin"` or `"work/2026"`.
3. **Optional `parentId`**: If `null`, the folder is created at the root level of the user's vault; if provided, it becomes a subfolder inside `parentId`.

---

## 📁 File 47: `filevault/src/main/java/com/filevault/modules/file/dto/CreateFolderRequest.java`

### What is this file?
An inbound validation DTO representing a request to create a new virtual folder in the user's vault.

### Line-by-Line Breakdown:

- **`name`**: Required directory name (1–255 chars, no `/` or `\` slashes).
- **`parentId`**: Optional parent folder `UUID` (`null` for root-level directories).

---

## 💡 Core Concept: The Heart of the Vault (`FileService`)

`FileService.java` is the central orchestrator of our Secure File Vault. It ties together **8 components** we built across Phases 2–5 into one cohesive workflow:

```text
  [MultipartFile Upload]
         │
         ├──► 1. Quota Check (`User.usedStorageBytes + size <= quota`)
         ├──► 2. Duplicate Name Check (`UserFileRepository`)
         ├──► 3. Magic-Byte MIME Verification (`MimeTypeDetector`)
         ├──► 4. Streaming SHA-256 Digest (`HashUtils`)
         │
         ▼
  [CAS Deduplication Check: `FileContentRepository.findBySha256Hash(hash)`]
         ├── FOUND?     ──► Increment `referenceCount` (0 disk bytes written!)
         └── NOT FOUND? ──► Write sharded blob via `StorageService.store(...)`
         │
         ▼
  [Save `UserFile` + Update `User.usedStorageBytes` + Return `UploadResponse`]
```

### Key Java Feature Used: `record`
Inside `FileService`, we define two compact `public record` types (`FileDownload` and `FolderSummary`):
- Introduced in Java 16, a `record` is an **immutable data carrier**—Java automatically generates the `private final` fields, constructor, getters (`metadata()`, `resource()`), `equals()`, `hashCode()`, and `toString()` in a single line!

---

## 📁 File 48: `filevault/src/main/java/com/filevault/modules/file/service/FileService.java`

### What is this file?
The core business service managing file uploads with CAS deduplication, streaming downloads, dynamic Criteria search, virtual folder creation/listing, storage statistics, and reference-counted file deletion.

### Line-by-Line Breakdown:

1. **`uploadFile(...)` (`@Transactional`)**:
   - Validates non-empty file and sanitized filename (blocking `..` traversal).
   - Verifies user storage quota before touching disk.
   - Verifies no duplicate filename exists in the target folder.
   - Inspects true magic-byte MIME type via `MimeTypeDetector` and calculates SHA-256 via `HashUtils`.
   - Performs CAS deduplication lookup: reuses existing `FileContent` (incrementing `referenceCount`) or stores a new sharded blob via `StorageService`.
   - Saves `UserFile`, updates `User.usedStorageBytes`, and returns `UploadResponse`.
2. **`downloadFile(...)` (`@Transactional`)**:
   - Verifies ownership via `findByIdAndUserId`, increments `downloadCount`, loads streamable `Resource`, and returns `FileDownload`.
3. **`deleteFile(...)` (`@Transactional`)**:
   - Deletes `UserFile`, flushes to release the `ON DELETE RESTRICT` foreign key, credits back `User.usedStorageBytes`, decrements `FileContent.referenceCount`, and **only deletes the physical blob from disk when `referenceCount == 0`**.
4. **`searchFiles(...)` (`@Transactional(readOnly = true)`)**:
   - Delegates `FileSearchCriteria` + `Pageable` to `UserFileSpecification.withFilters(...)` and `UserFileRepository.findAll(spec, pageable)`.
5. **`createFolder(...)` & `listFolders(...)`**:
   - Tenant-isolated folder creation (with duplicate sibling checks) and sorted A–Z folder listing.
6. **`getStorageStats(...)`**:
   - Aggregates logical bytes, physical bytes, and file counts into `StorageStatsResponse`.

---

## 💡 Core Concept: Multipart File Uploads, Streaming Downloads & Pagination (`FileController`)

### 1. How File Uploads Differ From JSON Requests (`MultipartFile`)
- Normal endpoints (`@RequestBody`) receive small JSON text.
- File uploads send binary bytes using **`multipart/form-data`** (`consumes = MediaType.MULTIPART_FORM_DATA_VALUE`).
- `@RequestParam("file") MultipartFile file` binds the uploaded binary stream + metadata (`getOriginalFilename()`, `getSize()`, `getInputStream()`).

### 2. Streaming Downloads with `ResponseEntity<Resource>` & `Content-Disposition`
When a client calls `GET /api/v1/files/{id}/download`:
- We do **not** wrap the file in `ApiResponse` JSON—we stream raw file bytes directly!
- **`HttpHeaders.CONTENT_DISPOSITION`** (`ContentDisposition.attachment().filename(...)`): Tells the browser *"Download this file to the user's Downloads folder with its original filename instead of trying to execute or display it inline."*
- **`ContentType`**: Uses the verified `actualMimeType` (from Apache Tika), not the spoofable `declaredMimeType`.

### 3. Automatic Pagination & Sorting (`Pageable` & `@PageableDefault`)
In `GET /api/v1/files/search?filename=tax&page=0&size=20&sort=createdAt,desc`:
- Spring MVC automatically parses `page`, `size`, and `sort` query parameters into a `Pageable` object!
- `@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)` sets sensible defaults if the client omits them.

---

## 📁 File 49: `filevault/src/main/java/com/filevault/modules/file/controller/FileController.java`

### What is this file?
The REST controller exposing `/api/v1/files/**` endpoints for file uploads, streaming downloads, metadata inspection, directory listing, dynamic search, deletion, virtual folders, and storage statistics.

### Endpoint Summary:
- `POST /api/v1/files/upload` (`201 Created`): Multipart upload with CAS deduplication.
- `GET /api/v1/files/{id}/download` (`200 OK`): Streaming binary file download.
- `GET /api/v1/files/{id}` (`200 OK`): Single file metadata lookup.
- `GET /api/v1/files` (`200 OK`): List files in root or specific `folderId`.
- `GET /api/v1/files/search` (`200 OK`): Paginated dynamic Criteria search.
- `DELETE /api/v1/files/{id}` (`200 OK`): Reference-counted deletion.
- `POST /api/v1/files/folders` (`201 Created`): Create virtual folder.
- `GET /api/v1/files/folders` (`200 OK`): List folders in root or `parentId`.
- `GET /api/v1/files/stats` (`200 OK`): User & CAS deduplication statistics.

---

# Phase 6: Sharing, Access Control & Public Downloads

## 💡 Core Concept: Granular User-to-User File Sharing (`FileShare`)

### 1. Why Do We Need a `file_shares` Table?
Look at `FileVisibility` (Step 35):
- `PRIVATE`: Only the owner can access the file.
- `PUBLIC`: Anyone on the internet with the link can access the file.
- **`SHARED`**: The file is NOT public to the internet, **but** Alice wants to grant access specifically to Bob (`READ` or `DOWNLOAD`)!

To model a **many-to-many** relationship with extra attributes (permission level + timestamp) between `UserFile` and `User`, we use a **Join Entity** (`FileShare` mapped to `file_shares`).

### 2. Composite Unique Constraint (`uq_file_shares_file_user`)
In `V1__initial_schema.sql`:
```sql
CONSTRAINT uq_file_shares_file_user UNIQUE (file_id, shared_with_user_id)
```
Alice cannot have two duplicate share rows for the exact same file with Bob—if she updates Bob's permission from `READ` to `DOWNLOAD`, we update the existing `FileShare` row rather than inserting a duplicate!

---

## 📁 File 50: `filevault/src/main/java/com/filevault/modules/share/entity/FileShare.java`

### What is this file?
The JPA entity mapping the `file_shares` table. Tracks explicit access grants between a `UserFile` and a recipient `User`, including their `SharePermission` (`READ` or `DOWNLOAD`).

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Entity`: Marks this class as a persistent JPA entity mapped to a database table.
- `@Table(name = "file_shares", uniqueConstraints = ...)`:
  - Maps to the `file_shares` table in PostgreSQL.
  - Declares `@UniqueConstraint(name = "uq_file_shares_file_user", columnNames = {"file_id", "shared_with_user_id"})` so a single recipient cannot have two duplicate permission rows for the same file.
- `@Getter`, `@Setter`, `@NoArgsConstructor`, `@AllArgsConstructor`, `@Builder`: Lombok annotations generating getters, setters, required JPA no-arg constructor, all-arg constructor, and fluent Builder.

#### Nested Enum & Fields:
- **`public enum SharePermission { READ, DOWNLOAD }`**:
  - A closed set of two allowed permission levels matching PostgreSQL `CHECK (permission IN ('READ', 'DOWNLOAD'))`:
    - `READ`: Recipient can view the file's metadata in their "Shared With Me" list, but **cannot** download the physical bytes.
    - `DOWNLOAD`: Recipient can both view metadata AND stream-download the file.
- **`id`**: Random UUID primary key (`@GeneratedValue(strategy = GenerationType.UUID)`).
- **`file`**: `@ManyToOne(fetch = FetchType.LAZY)` pointing to the shared `UserFile`. Loaded lazily so querying shares doesn't unnecessarily pull full file graphs unless needed.
- **`sharedWithUser`**: `@ManyToOne(fetch = FetchType.LAZY)` pointing to the recipient `User`.
- **`permission`**: `@Enumerated(EnumType.STRING)` storing `"READ"` or `"DOWNLOAD"` as readable text in PostgreSQL (never ordinal integers!). Defaults to `SharePermission.READ`.
- **`createdAt`**: Immutable audit timestamp (`@CreationTimestamp`) recording when the share grant was created.

---

## 💡 Core Concept: Querying & Revoking File Shares (`FileShareRepository`)

### Bidirectional Lookup Patterns
In a file-sharing system, **two different people** ask two opposite questions:
1. **The File Owner (Alice)** asks: *"Who have I shared `budget.xlsx` with?"* $\rightarrow$ `findByFileId(fileId)`
2. **The Recipient (Bob)** asks: *"Which files have other people shared with me?"* ("Shared With Me" tab) $\rightarrow$ `findBySharedWithUserId(userId)`
3. **Permission Enforcement**: When Bob tries to download Alice's file, `ShareService` checks `findByFileIdAndSharedWithUserId(fileId, bobId)` to verify both that a share exists AND whether Bob has `DOWNLOAD` permission (not just `READ`).
4. **Automatic Visibility Cleanup**: When Alice revokes a share (`deleteByFileIdAndSharedWithUserId`), `ShareService` checks `existsByFileId(fileId)`. If `false` (no shares left), it automatically flips the file's visibility back to `PRIVATE`!

---

## 📁 File 51: `filevault/src/main/java/com/filevault/modules/share/repository/FileShareRepository.java`

### What is this file?
The Spring Data JPA repository for `FileShare`, providing bidirectional share lookups, permission verification, share revocation, and active-share existence checks.

### Line-by-Line Breakdown:

1. **`findByFileIdAndSharedWithUserId(UUID fileId, UUID sharedWithUserId)`**:
   - Looks up a single share grant between one file and one recipient.
   - Used in two places: (a) checking if Bob is allowed to view/download Alice's file, and (b) updating Bob's existing permission without violating the unique constraint `uq_file_shares_file_user`.
2. **`findByFileId(UUID fileId)`**:
   - Returns every share grant on a specific file so the owner can see who has access.
3. **`findBySharedWithUserId(UUID sharedWithUserId)`**:
   - Powers the recipient's **"Shared With Me"** view by finding every file shared with them.
4. **`deleteByFileIdAndSharedWithUserId(UUID fileId, UUID sharedWithUserId)`**:
   - Derived delete query that removes a specific user's access to a file when the owner revokes sharing.
5. **`existsByFileId(UUID fileId)`**:
   - Fast boolean check returning `true` if any share grants still remain on the file (if `false`, `ShareService` flips the file back to `PRIVATE`).

---

## 💡 Core Concept: Designing User-Friendly Share Payloads (`ShareRequest`)

### 1. Why Share by `targetUsername` Instead of `UUID`?
In real applications, Alice knows her colleague's username (`"bob"`), **not** Bob's internal 128-bit database UUID (`9b1deb4d-...`). Accepting `targetUsername` makes the API human-friendly while `ShareService` resolves it to Bob's `User` entity on the backend.

### 2. Automatic Enum Validation with Jackson & `@NotNull`
In `ShareRequest.java`:
- `permission` uses the `SharePermission` enum (`READ` or `DOWNLOAD`) instead of a raw `String`.
- `@NotNull` rejects missing `permission` fields, and Jackson automatically rejects any invalid string (like `"DELETE"`) before `ShareService` even runs! *(Remember: `@NotBlank` only works on `String`, while `@NotNull` works on enums and objects!)*

---

## 📁 File 52: `filevault/src/main/java/com/filevault/modules/share/dto/ShareRequest.java`

### What is this file?
An inbound validation DTO representing a request from a file owner to share a file with another registered user under a specified permission level.

### Line-by-Line Breakdown:

- **`@Getter`, `@Setter`, `@NoArgsConstructor`, `@AllArgsConstructor`, `@Builder`**: Enables Jackson JSON deserialization and clean test construction.
- **`targetUsername`**: Annotated with `@NotBlank` — the recipient user's login handle.
- **`permission`**: Annotated with `@NotNull` — the `SharePermission` (`READ` or `DOWNLOAD`) to grant.

---

## 💡 Core Concept: Access Control Enforcement & Upsert Sharing (`ShareService`)

### 1. The Security Bouncer Analogy (Who Can Download What?)
When someone tries to download a file via `ShareService`:
- **Public Route (`downloadPublicFile`)**: Only allowed if `file.getVisibility() == FileVisibility.PUBLIC`. Otherwise returns `403 Forbidden`.
- **Authenticated Shared Route (`downloadSharedFile`)**:
  1. Are you the **Owner** (`file.getUser().getId().equals(requester.getId())`)? $\rightarrow$ Allowed!
  2. Is the file **PUBLIC**? $\rightarrow$ Allowed!
  3. Is there an explicit **`FileShare`** record for you with **`SharePermission.DOWNLOAD`**? $\rightarrow$ Allowed!
  4. If you only have **`READ`** permission, or no share exists $\rightarrow$ Rejected with **`403 Forbidden`**!

### 2. The "Upsert" Pattern (Update or Insert)
Because `file_shares` has a unique constraint `(file_id, shared_with_user_id)`:
- If Alice already shared `notes.pdf` with Bob as `READ`, and now shares it again as `DOWNLOAD`, we look up the existing `FileShare` first (`findByFileIdAndSharedWithUserId`).
- If present, we **update** `permission` on the existing row; if absent, we **insert** a new `FileShare` row!

---

## 📁 File 53: `filevault/src/main/java/com/filevault/modules/share/service/ShareService.java`

### What is this file?
The business service managing explicit user-to-user file shares, permission updates, share revocation, visibility toggles (`PRIVATE`, `PUBLIC`, `SHARED`), and access-controlled file downloads.

### Line-by-Line Breakdown:

#### 1. `public record ShareSummary(...)` & `fromEntity(FileShare share)`:
- A Java 16 **`record`** is a compact shorthand for an immutable data-carrier class. Java automatically generates `private final` fields, constructor, accessor methods (`id()`, `fileId()`, `filename()`, `sharedWithUsername()`, `permission()`, `createdAt()`), `equals()`, `hashCode()`, and `toString()`.
- `fromEntity(FileShare share)` is a **static factory method** that converts a raw JPA `FileShare` entity into a safe `ShareSummary` DTO so we never leak internal `User` or `UserFile` database objects to the browser.

#### 2. `shareWithUser(String ownerUsername, UUID fileId, ShareRequest request)` (`@Transactional`):
- Loads the owner (`getUserByUsername`) and verifies file ownership (`findByIdAndUserId`). If someone else tries to share Alice's file, `findByIdAndUserId` returns empty and throws `404 Not Found`.
- Loads the recipient user (`getUserByUsername(request.getTargetUsername())`) and blocks self-sharing (`400 Bad Request`).
- **Upsert Logic**: Calls `fileShareRepository.findByFileIdAndSharedWithUserId(...)`:
  - `.map(existing -> ...)`: If a share already exists for Bob, updates `permission` on that existing row.
  - `.orElseGet(() -> ...)`: Otherwise builds a brand-new `FileShare`.
- If the file's visibility is currently `PRIVATE`, automatically upgrades it to `FileVisibility.SHARED`.

#### 3. `revokeShare(String ownerUsername, UUID fileId, String targetUsername)` (`@Transactional`):
- Verifies file ownership, deletes the recipient's `FileShare` row, and calls `flush()` so the deletion hits PostgreSQL immediately.
- Checks `!fileShareRepository.existsByFileId(fileId)`: if that was the **last** active share on the file and visibility is `SHARED`, automatically flips the file back to `FileVisibility.PRIVATE`.

#### 4. `listFileShares(...)` & `listSharedWithMe(...)` (`@Transactional(readOnly = true)`):
- `listFileShares`: Owner view ("Who can see my file?").
- `listSharedWithMe`: Recipient view ("Which files were shared with me?").
- Both use `.stream().map(ShareSummary::fromEntity).toList()` to transform `List<FileShare>` entities into `List<ShareSummary>` DTOs.

#### 5. `updateVisibility(String ownerUsername, UUID fileId, FileVisibility visibility)` (`@Transactional`):
- Verifies ownership and updates `userFile.setVisibility(visibility)` (`PRIVATE`, `PUBLIC`, or `SHARED`).

#### 6. `downloadSharedFile(...)` & `downloadPublicFile(...)` (`@Transactional`):
- **`downloadSharedFile`**:
  - Evaluates `isOwner` and `isPublic`.
  - `if (!isOwner && !isPublic)`: If the requester is neither the owner nor is the file public, checks `file_shares` for `(fileId, requesterId)` and verifies `permission == SharePermission.DOWNLOAD` (throwing `403 Forbidden` otherwise).
  - Increments `downloadCount`, saves, and streams the physical blob via `storageService.loadAsResource(...)`.
- **`downloadPublicFile`**:
  - Strictly checks `userFile.getVisibility() == FileVisibility.PUBLIC` (`403 Forbidden` if not), increments `downloadCount`, and streams the file without requiring a JWT token.

---

## 💡 Core Concept: Protected vs. Public Endpoints in `ShareController`

Remember `SecurityConfig.java` (Step 21):
```java
.requestMatchers("/api/v1/shares/public/**").permitAll()
```
`ShareController` exposes **both** authenticated endpoints (requiring a JWT Bearer token) and one **public** endpoint (`/api/v1/shares/public/{fileId}/download`) that anyone on the internet can hit without logging in!

### Endpoint Summary:
| Method | Path | Auth Required? | Purpose |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/shares/{fileId}` | Yes (Owner) | Share file with `targetUsername` (`READ` or `DOWNLOAD`) |
| `DELETE` | `/api/v1/shares/{fileId}?targetUsername=...` | Yes (Owner) | Revoke a user's share access |
| `GET` | `/api/v1/shares/{fileId}` | Yes (Owner) | List all users who have access to this file |
| `GET` | `/api/v1/shares/shared-with-me` | Yes (Recipient) | List all files shared *with* the caller |
| `PATCH` | `/api/v1/shares/{fileId}/visibility?visibility=...` | Yes (Owner) | Toggle `PRIVATE`, `PUBLIC`, or `SHARED` |
| `GET` | `/api/v1/shares/{fileId}/download` | Yes | Download file if owner, public, or `DOWNLOAD` share |
| `GET` | `/api/v1/shares/public/{fileId}/download` | **No (Public)** | Anonymous download if `visibility == PUBLIC` |

---

## 📁 File 54: `filevault/src/main/java/com/filevault/modules/share/controller/ShareController.java`

### What is this file?
The REST controller exposing `/api/v1/shares/**` endpoints for managing user-to-user file shares, visibility toggles, and access-controlled or public file downloads.

### Line-by-Line Breakdown:

- **Class Annotations**:
  - `@RestController` + `@RequestMapping("/api/v1/shares")`: Routes all `/api/v1/shares/...` HTTP requests to this controller and serializes return values to JSON.
  - `@RequiredArgsConstructor`: Injects `ShareService` via constructor injection.
  - `@Tag(name = "File Sharing", ...)`: Groups all sharing endpoints under one section in Swagger UI.
- **Endpoint Methods**:
  - `shareFile`: `@PostMapping("/{fileId}")` extracts `{fileId}` from the URL via `@PathVariable`, validates the JSON body with `@Valid @RequestBody ShareRequest`, and returns `201 Created`.
  - `revokeShare`: `@DeleteMapping("/{fileId}")` reads `?targetUsername=...` via `@RequestParam` and revokes that user's share.
  - `listFileShares`: `@GetMapping("/{fileId}")` returns all recipients for an owned file.
  - `listSharedWithMe`: `@GetMapping("/shared-with-me")` returns all files shared with the caller.
  - `updateVisibility`: `@PatchMapping("/{fileId}/visibility")` uses HTTP **`PATCH`** (partial update—changing only the `visibility` field rather than replacing the entire file).
  - `downloadSharedFile` & `downloadPublicFile`: Both delegate to the private helper `buildDownloadResponse(FileDownload)`, which sets `Content-Disposition: attachment` (forcing safe download), verified `actualMimeType`, and `Content-Length` without duplicating code.

---

# Phase 7: Admin Panel & Audit Logging

## 💡 Core Concept: System-Wide Administrative Oversight (`AdminService`)

All user endpoints (`FileService`, `ShareService`) enforce **tenant isolation**—Alice can only see Alice's files and stats.
In **Phase 7**, we build the **Admin Control Plane** (strictly restricted to `ROLE_ADMIN` in `SecurityConfig.java` via `.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")`):
- **Global CAS Analytics**: Aggregates total logical bytes across *every* user vs. total physical bytes stored on disk, revealing true platform-wide deduplication efficiency!
- **User Oversight & Quota Management**: Lists all registered users and allows admins to increase/adjust a user's `storageQuotaBytes`.
- **Moderation / Override Deletion**: Allows an admin to delete any `UserFile` by ID, refunding the owner's quota and pruning the physical CAS blob if `referenceCount` drops to 0.

---

## 📁 File 55: `filevault/src/main/java/com/filevault/modules/admin/service/AdminService.java`

### What is this file?
The administrative service providing system-wide storage analytics, paginated user/file listings, user quota adjustments, and admin file deletion.

### Line-by-Line Breakdown:

1. **`getSystemStorageStats()` (`@Transactional(readOnly = true)`)**:
   - Fetches all users, extracts `usedStorageBytes` from each via `.mapToLong(User::getUsedStorageBytes)`, and sums them into `totalLogicalBytes`.
   - Calls `fileContentRepository.getTotalPhysicalStorageBytes()` for actual disk bytes used across all unique CAS blobs.
   - Packages totals and counts into `StorageStatsResponse.of(...)` (which calculates saved bytes, deduplication ratio, and savings percentage).
2. **`getAllUsers(Pageable pageable)` & `getAllFiles(Pageable pageable)`**:
   - Instead of loading every row in the database at once, accepts a `Pageable` (e.g., page 0, 20 items) and returns a `Page<T>` (paginated slice + total count).
   - Uses `.map(UserProfileResponse::fromEntity)` / `.map(FileResponse::fromEntity)` (Java method references) to convert every entity on that page into a safe DTO.
3. **`updateUserQuota(UUID userId, long newQuotaBytes)` (`@Transactional`)**:
   - Rejects negative quotas (`400 Bad Request`).
   - Looks up `User` via `userRepository.findById(userId).orElseThrow(...)` (throwing `404 Not Found` if missing), updates `storageQuotaBytes`, saves, and returns `UserProfileResponse.fromEntity(saved)`.
4. **`deleteAnyFile(UUID fileId)` (`@Transactional`)**:
   - Loads `UserFile`, deletes it, and calls `flush()` to satisfy PostgreSQL's `ON DELETE RESTRICT` constraint on `file_contents`.
   - Refunds `fileSize` back to the owner's `usedStorageBytes`.
   - Decrements `FileContent.referenceCount` and deletes the physical disk blob (`storageService.delete(...)`) **only** when `referenceCount == 0`.

---

## 💡 Core Concept: Securing the Admin Control Plane (`AdminController`)

### How Role-Based Access Control (RBAC) Protects `/api/v1/admin/**`
In `SecurityConfig.java` (Step 21), we wrote:
```java
.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
```
Because of that single security rule:
- If a regular `ROLE_USER` (like Alice) tries to call `GET /api/v1/admin/users`, Spring Security **blocks the request before it even reaches `AdminController`** and returns `403 Forbidden`!
- Only a user whose JWT carries `ROLE_ADMIN` is allowed inside.

### How `@PageableDefault` Works
On paginated endpoints (`GET /api/v1/admin/users` and `GET /api/v1/admin/files`):
- `@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable`
- If the admin sends no query parameters, Spring automatically requests **Page 0, 20 items, sorted newest-first**.
- If the admin sends `?page=2&size=50&sort=username,asc`, Spring overrides the defaults with those exact parameters!

---

## 📁 File 56: `filevault/src/main/java/com/filevault/modules/admin/controller/AdminController.java`

### What is this file?
The REST controller exposing `/api/v1/admin/**` endpoints for platform-wide storage analytics, paginated user/file inspection, user quota updates, and admin file deletion.

### Line-by-Line Breakdown:

1. **`getSystemStats()` (`GET /api/v1/admin/stats`)**:
   - Calls `adminService.getSystemStorageStats()` and returns `200 OK` wrapping `StorageStatsResponse`.
2. **`getAllUsers(Pageable pageable)` (`GET /api/v1/admin/users`)**:
   - Accepts automatic `Pageable` query parameters (`page`, `size`, `sort`) and returns `200 OK` wrapping `Page<UserProfileResponse>`.
3. **`getAllFiles(Pageable pageable)` (`GET /api/v1/admin/files`)**:
   - Returns `200 OK` wrapping `Page<FileResponse>` across all users.
4. **`updateUserQuota(@PathVariable UUID userId, @RequestParam long quotaBytes)` (`PATCH /api/v1/admin/users/{userId}/quota`)**:
   - Extracts `userId` from the URL path and `quotaBytes` from `?quotaBytes=...`, then calls `adminService.updateUserQuota(...)`.
5. **`deleteAnyFile(@PathVariable UUID fileId)` (`DELETE /api/v1/admin/files/{fileId}`)**:
   - Extracts `fileId` from the URL path and calls `adminService.deleteAnyFile(fileId)`.

---

> 📌 *Note: This document has concluded. Project documentation and step-by-step breakdowns continue in the active notes file: [NOTES_5.md](file:///home/rzn/Projects/filevault_java/NOTES_5.md).*


















