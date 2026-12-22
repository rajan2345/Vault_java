# 📚 Secure File Vault — Guided Implementation Notes (Part 6)

> 📌 **Scope**: Phase B line-by-line explanations for features built from [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md) (continuing after archived `NOTES_1–5.md`).

---

## Idea #1 — File 1: `ShareService.java` (View-Only Preview Gate & XSS Blocklist)

### 1. Core Concept & Real-World Analogy
Think of `ShareService` as the **Security Guard at the Museum Door**:
- **`downloadSharedFile(...)`** checks: *"Do you own this painting, is it free to the public, or do you have a `DOWNLOAD` (take-home) ticket?"* If you only have a `READ` ticket, it says **403 Forbidden**.
- **`previewSharedFile(...)`** checks: *"Do you own this, is it `PUBLIC`, or do you have ANY valid ticket (`READ` OR `DOWNLOAD`)?"*
- **AND one extra safety check**: Even with a valid ticket, the guard inspects what's inside the frame (`actualMimeType`). If it's an active script/HTML/SVG (`image/svg+xml`, `text/html`, `.exe`, `.sh`), the guard refuses to display it inline inside your browser tab because it could run malicious JavaScript (**Stored XSS**)!

### 2. Why `@Transactional(readOnly = true)` Here?
| Method | Annotation | Why? |
| :--- | :--- | :--- |
| `downloadSharedFile` | `@Transactional` | Writes `downloadCount + 1` back to PostgreSQL (`UPDATE user_files`). |
| `previewSharedFile` | `@Transactional(readOnly = true)` | **Zero DB writes!** Tells Hibernate to skip dirty-checking snapshots and tells PostgreSQL this is a read-only transaction (faster & lighter). |

### 3. Code Added to `ShareService.java`
1. **`BLOCKED_PREVIEW_MIME_TYPES` (`Set<String>`)**:
   - `Set.of(...)` creates an immutable, `O(1)` lookup set of dangerous MIME types (`text/html`, `application/xhtml+xml`, `image/svg+xml`, `application/javascript`, `text/javascript`, `application/x-msdownload`, `application/x-sh`, `application/x-executable`).
2. **Normalizing `actualMimeType`**:
   - Some MIME types include parameters like `text/html; charset=utf-8`. Stripping everything after `;` (`split(";")[0].trim().toLowerCase(Locale.ROOT)`) guarantees `"text/html; charset=utf-8"` is still caught by `"text/html"` in the blocklist!
3. **Access & Resource Loading**:
   - Loads `User` and `UserFile`.
   - If `!isOwner && !isPublic`, calls `fileShareRepository.findByFileIdAndSharedWithUserId(fileId, requester.getId())`—unlike `downloadSharedFile`, we do **not** reject `SharePermission.READ`!
   - Calls `storageService.loadAsResource(userFile.getContent().getStoragePath())` and returns `new FileDownload(userFile, resource)`.

---

## Idea #1 — File 2: `ShareController.java` (`GET /api/v1/shares/{fileId}/preview` + `206 Partial Content`)

### 1. Core Concept & Real-World Analogy
Think of **`ShareController`** as the **Packaging & Delivery Counter**:
- **`/download`** stamps the box with **`Content-Disposition: attachment`** $\rightarrow$ browser says *"Put this in `Downloads/`."*
- **`/preview`** stamps the box with **`Content-Disposition: inline`** $\rightarrow$ browser says *"Open this right here on screen (in a tab, `<img>`, `<iframe>`, `<video>`, or `<audio>`)."*
- **For Video & Audio (`video/*`, `audio/*`) — The Netflix Chapter Analogy**:
  Instead of handing you the whole 50 MB movie before you can press Play, the server hands you **1 MB slices (`ResourceRegion`)** whenever your browser asks with **`Range: bytes=start-end`**, returning **HTTP `206 Partial Content`**!

```text
Browser (video scrub to 0:45):
  GET /api/v1/shares/{fileId}/preview
  Range: bytes=1048576-2097151
         │
         ▼
ShareController.buildPreviewResponse(...)
  1. Checks MIME type (audio/* or video/*?) & parses HttpRange
  2. Caps slice at CHUNK_SIZE_BYTES (1 MB)
  3. Returns HTTP 206 Partial Content + ResourceRegion(resource, start, length)
         │
         ▼
Spring MVC ResourceRegionHttpMessageConverter
  Automatically writes Content-Range: bytes 1048576-2097151/<total>
  and streams ONLY those 1 MB from disk!
```

### 2. Key Annotations, Types & Security Headers Explained
| Code / Header | What It Does & Why It Matters |
| :--- | :--- |
| **`@RequestHeader HttpHeaders requestHeaders`** | Injects all incoming HTTP headers so we can read `Range` via `requestHeaders.getRange()`. |
| **`ResponseEntity<?>`** | Allows the same endpoint to return either **`ResourceRegion` (`206 Partial Content`)** for byte-range media requests or **`Resource` (`200 OK`)** for normal inline previews. |
| **`HttpRange` & `ResourceRegion`** | Spring classes implementing RFC 7233 byte-range streaming. `Math.min(CHUNK_SIZE_BYTES, end - start + 1)` protects server memory/bandwidth if a client requests `bytes=0-` (whole file). |
| **`ContentDisposition.inline()`** | Tells the browser to render images, GIFs, PDFs, audio, video, and text inside the tab/viewer instead of forcing Save-As. |
| **`X-Content-Type-Options: nosniff`** | Stops browsers from guessing/executing a disguised file type (blocks MIME-sniffing XSS). |
| **`Cache-Control: no-store`** | Prevents sensitive previews from remaining in the browser's local disk cache. |
| **`Accept-Ranges: bytes`** | Advertises to media players that byte-range seeking (`Range` header) is supported. |

### 3. Why `downloadCount` Is NOT Incremented
Only `downloadSharedFile(...)` calls `incrementDownloadCount()`; previewing uses `ShareService.previewSharedFile(...)` which is `@Transactional(readOnly = true)` so browsing previews stays fast and never inflates download metrics.

---

## Idea #1 — File 3: `SecurityConfig.java` + `RateLimitFilter.java` (Permitting `/viewer.html`)

### 1. Why Is This Change Needed?
Spring Boot serves static files placed in `src/main/resources/static/` automatically (so `viewer.html` is served at `http://localhost:8080/viewer.html`).
However, **opening a URL in a browser tab does NOT send an `Authorization: Bearer <jwt>` header**:
- In **`SecurityConfig.java`**: `.anyRequest().authenticated()` would block `/viewer.html` with `401/403` before the viewer UI could even load!
- In **`RateLimitFilter.java`**: `shouldNotFilter(...)` skips `/viewer.html` so opening the static viewer shell doesn't burn rate-limit tokens.

### 2. Is Permitting `/viewer.html` Safe?
**Yes!** The HTML file itself contains **zero user data**—it is just an empty viewer frame. When you click **"Load Preview"** inside `viewer.html`, it calls `GET /api/v1/shares/{fileId}/preview`, which is **still strictly protected by JWT + ownership/share checks + XSS blocklist**!

---

## Idea #1 — File 4: `src/main/resources/static/viewer.html` (Google Drive-Style Multi-Media Viewer)

### 1. Core Concept & Real-World Analogy
Standard `<img src="...">`, `<video src="...">`, and `<iframe src="...">` tags **cannot attach an `Authorization: Bearer <jwt>` header**. Putting JWTs in the URL (`?token=...`) would leak them into browser history and server logs.

Instead, `viewer.html` acts like a **secure museum kiosk**:
1. You hand it your `File ID` and JWT badge.
2. JavaScript calls `fetch('/api/v1/shares/{fileId}/preview', { headers: { Authorization: 'Bearer ' + token } })`.
3. It receives the bytes as an in-memory `Blob` and wraps it in a temporary browser-only `blob:` URL via `URL.createObjectURL(blob)`.
4. Based on the verified `Content-Type` response header, it chooses the right player:
   - `image/*` (PNG, JPG, GIF, WebP) $\rightarrow$ `<img>`
   - `video/*` $\rightarrow$ `<video controls controlsList="nodownload">`
   - `audio/*` $\rightarrow$ `<audio controls controlsList="nodownload">`
   - `application/pdf` $\rightarrow$ `<iframe src="blob:...#toolbar=0">`
   - `text/*`, `application/json`, `application/xml` $\rightarrow$ `<pre>` using **`textContent`** (never `innerHTML`, stopping DOM XSS!)
5. When loading a new file, it calls **`URL.revokeObjectURL(previousUrl)`** to free the old file's RAM!

### 2. Why `textContent` Instead of `innerHTML`?
Using `pre.textContent = text` tells the browser to print characters like `<script>alert(1)</script>` literally on screen instead of parsing or executing them as HTML (**DOM XSS defense**).

### 3. Complete Section-by-Section & Line-by-Line Walkthrough

A single HTML file has **3 layers** working together inside your browser:
1. **`<style>` (CSS — Paint & Layout)**: Colors (`:root` variables like `--bg`), centering the box (`.container`), styling inputs/button, and sizing previews inside `.stage` (`max-width: 100%; max-height: 75vh` so huge 4K images don't blow past your screen).
2. **`<body>` (HTML — Skeleton)**:
   - `<input id="fileId" type="text">` — Box where you paste the file's UUID.
   - `<input id="jwt" type="password">` — Box where you paste the JWT (`type="password"` masks it with dots so nobody shoulder-surfs your token).
   - `<button onclick="loadPreview()">` — Clicking this triggers the JavaScript function `loadPreview()`.
   - `<div id="status">` — Text bar showing *"Loading..."*, *"Loaded inline preview..."*, or red HTTP errors.
   - `<div id="stage" oncontextmenu="return false;">` — The empty canvas where the image/video/audio/PDF/text gets injected. `oncontextmenu="return false;"` disables the right-click menu inside the preview area.
3. **`<script>` (JavaScript — The Engine)**:

```text
User clicks "Load Preview"
         │
         ▼
1. Read fileId & jwt -> validate neither is empty
         │
         ▼
2. If an older preview exists: URL.revokeObjectURL(currentObjectUrl)  [frees RAM!]
         │
         ▼
3. fetch('/api/v1/shares/{fileId}/preview', { Authorization: 'Bearer <jwt>' })
         │
         ▼
4. Did Spring Boot return 200 OK?
   ├── NO (401/403/404): read error body -> throw Error -> print in red in #status
   └── YES (200): read Content-Type header (strip "; charset=utf-8")
         │
         ├── text/*, json, xml ──► res.text() ──► <pre> with pre.textContent = text
         └── image / video / audio / pdf
                  │
                  ▼
             res.blob() ──► URL.createObjectURL(blob) = "blob:http://localhost:8080/..."
                  ├── image/*          ──► <img>
                  ├── video/*          ──► <video controls controlsList="nodownload">
                  ├── audio/*          ──► <audio controls controlsList="nodownload">
                  └── application/pdf  ──► <iframe src="blob:...#toolbar=0">
```

### 4. Every Confusing JavaScript / Browser Line Explained

| Line / Syntax | Plain-English Meaning & Analogy |
| :--- | :--- |
| `let currentObjectUrl = null;` | A variable that remembers the temporary `blob:...` link of the *currently displayed* file so we can delete it from RAM when you load the next file. |
| `const params = new URLSearchParams(window.location.search);` | Reads query params from the URL bar (e.g., if you open `/viewer.html?fileId=abc-123`, it auto-fills the `fileId` box). We **never** read `jwt` from the URL because URLs get saved in browser history and server logs! |
| `async function loadPreview()` + `await fetch(...)` | Calling a backend server takes milliseconds/seconds. `async`/`await` tells JavaScript: *"Wait for the server reply without freezing the browser tab."* |
| `encodeURIComponent(fileId)` | Safely escapes special characters in `fileId` before putting it inside a URL path (prevents broken URLs or path injection). |
| `headers: { Authorization: \`Bearer ${jwt}\` }` | Backticks (`` `...` ``) are JavaScript template strings (like Java `String.format`). This attaches the exact JWT header Spring Security's `JwtAuthenticationFilter` expects. |
| `if (!res.ok)` | `fetch()` does **not** automatically throw errors on `403` or `404`! `res.ok` is `true` only for `200–299`. So we manually check `!res.ok` and throw an error so our `catch (err)` block prints it in red. |
| `const rawType = res.headers.get('Content-Type')` | Reads the Apache Tika-verified `Content-Type` header sent by Spring Boot. `.split(';')[0].trim().toLowerCase()` turns `"text/plain; charset=utf-8"` into clean `"text/plain"`. |
| `const text = await res.text();` | Reads the response body as a plain UTF-8 string (used for text, JSON, XML). |
| `pre.textContent = text;` vs `innerHTML` | **`textContent`** prints `<script>alert(1)</script>` literally as harmless text. **`innerHTML`** would *execute* HTML/JavaScript (**DOM XSS vulnerability!**). |
| `const blob = await res.blob();` | **`Blob`** = *Binary Large Object* (raw bytes of an image, GIF, MP3, MP4, or PDF stored in browser RAM). |
| `currentObjectUrl = URL.createObjectURL(blob);` | Generates a fake, local-only URL like `blob:http://localhost:8080/9f1c2...` pointing straight to that `Blob` in browser RAM so `<img src="...">`, `<video>`, `<audio>`, and `<iframe>` can render it! |
| `URL.revokeObjectURL(currentObjectUrl);` | Destroys the old `blob:...` link and tells Chrome to free its RAM. Skipping this when previewing many large files causes a **memory leak**! |
| `video.setAttribute('controlsList', 'nodownload');` | Hides the built-in 3-dot **Download** button inside Chrome's HTML5 `<video>` and `<audio>` player controls. |
| `iframe.src = \`${currentObjectUrl}#toolbar=0\`;` | Tells Chrome's built-in PDF viewer to hide the top toolbar (download/print buttons) as a UX control. |
| `img.draggable = false;` | Stops users from dragging an image straight onto their Desktop to save it casually. |
| `stage.appendChild(img);` | Physically inserts the newly created `<img>` / `<video>` / `<pre>` element inside `<div id="stage">` so it appears on screen. |

### 5. Bonus SDE-1 Interview Gotcha (`fetch().blob()` vs. True Streaming)
- In `viewer.html`, `res.blob()` downloads the **entire** video into browser RAM before playing (great for files up to ~50 MB in a demo).
- **For multi-GB Netflix/YouTube videos**, a real production app cannot use `res.blob()`—instead, it issues a **short-lived signed cookie or signed query URL** so `<video src="...">` itself can fire automatic `Range: bytes=...` requests (`206 Partial Content`) directly against your `ShareController` / CDN!

---

## Idea #12 — File 1: `V2__add_share_expiry.sql` (Flyway Schema Evolution Migration)

### 1. Core Concept & Real-World Analogy
Think of **`V2__add_share_expiry.sql`** like adding an **"Expires On:" line** to an existing visitor-badge logbook without ripping out old pages:
- **Never edit `V1__initial_schema.sql`**: Flyway locks a checksum of `V1` inside PostgreSQL's `flyway_schema_history` table. Changing `V1` causes a checksum mismatch crash at startup!
- **Naming Convention (`V2__description.sql`)**: Capital `V` + version number `2` + **two underscores** `__` + snake_case description + `.sql`. Flyway automatically runs `V2` *once* right after `V1` on the next app startup!

### 2. Line-by-Line Breakdown
| SQL Line | What It Does & Why It Matters |
| :--- | :--- |
| `ALTER TABLE file_shares` | Modifies the existing `file_shares` table without dropping or losing any rows. |
| `ADD COLUMN expires_at TIMESTAMP WITH TIME ZONE;` | Adds a nullable UTC-aware expiration column. Nullable means **all existing shares stay valid** (`expires_at = NULL` = never expires). Using `WITH TIME ZONE` matches Java's `Instant` and avoids local-timezone bugs! |
| `CREATE INDEX idx_file_shares_expires_at ON file_shares(expires_at)` | Speeds up queries that look for expired shares (e.g., future cleanup jobs). |
| `WHERE expires_at IS NOT NULL;` | **PostgreSQL Partial Index**: Only rows that actually *have* an expiry date go into the index—saving RAM, disk space, and write overhead when most shares never expire! |

---

## Idea #12 — File 2: `FileShare.java` & `ShareRequest.java` (Expiry Field & Validation)

### 1. Core Concept (Rich Domain Method + Input Validation)
- **`FileShare.java` (Database Entity)**: Maps our new `expires_at` column (`Instant expiresAt`) and adds a small helper method **`isExpired()`** directly on the entity so every caller (`ShareService.previewSharedFile`, `downloadSharedFile`, `listSharedWithMe`) uses the **exact same expiration rule**:
  ```java
  public boolean isExpired() {
      return expiresAt != null && Instant.now().isAfter(expiresAt);
  }
  ```
- **`ShareRequest.java` (API Input DTO)**: Accepts an **optional** `expiresAt` timestamp in ISO-8601 UTC format (e.g., `"2026-12-31T23:59:59Z"`). Putting **`@Future`** on it tells Jakarta Bean Validation:
  - If `expiresAt` is `null` (omitted) $\rightarrow$ **Allowed!** (`@Future` ignores `null`, meaning permanent share).
  - If `expiresAt` is in the **past** $\rightarrow$ Automatically rejected with **HTTP `400 Bad Request`** before even touching PostgreSQL!

### 2. Why `Instant` Instead of `LocalDateTime`?
`LocalDateTime` has **no timezone** (e.g. "5:00 PM" in India vs New York is completely different!). `java.time.Instant` always represents an exact moment on the **UTC timeline**—matching PostgreSQL's `TIMESTAMP WITH TIME ZONE` cleanly!

---

## Idea #12 — File 3: `FilevaultApplication.java` (`@EnableAsync` — Turning On Background Execution)

### 1. Core Concept & Real-World Analogy
Putting `@Async` on `AuditService.logEvent(...)` is like bolting a **security camera** to the wall.
Putting **`@EnableAsync`** on `FilevaultApplication.java` is **plugging it into the power outlet!**

- **Without `@EnableAsync`**: Spring silently ignores `@Async`, so `auditLogRepository.save(...)` executes **synchronously** on the Tomcat HTTP thread—making every user upload/download wait for the audit `INSERT`!
- **With `@EnableAsync`**: Spring wraps `AuditService` in a dynamic **AOP Proxy**. When `ShareService` or `FileService` calls `auditService.logEvent(...)`, the proxy submits the work to a background thread pool and returns **immediately**!

```text
ShareService calls auditService.logEvent(...)
        │
        ▼
[ Spring AOP Proxy created by @EnableAsync ]
   ├── Tomcat HTTP thread returns 200 OK to user immediately!
   └── Background worker thread runs auditLogRepository.save(...) asynchronously
```

---

## Idea #12 — File 4: `ShareService.java` (Enforcing `410 Gone` Expiry + Live `@Async` Audit Events)

### 1. Core Concept
This file connects **both halves** of Idea #12 together:
1. **Exact-Second Expiry Enforcement (`410 Gone`)**: Every time Bob tries to `preview` or `download`, we call `share.isExpired()`. If expired, we throw **`HttpStatus.GONE` (`410`)**—not `404` or `403`—because RFC 9110 says `410 Gone` means *"this grant existed before and has expired."*
2. **Non-Blocking Audit Logging**: Because `AuditService.logEvent(...)` is called from an *external* bean (`ShareService`), Spring hits the AOP proxy created by `@EnableAsync` and records `FILE_SHARE`, `FILE_SHARE_REVOKE`, `FILE_DOWNLOAD`, and `FILE_PREVIEW` on a background thread!

### 2. Why `auditService.logEvent(...)` Works Even Inside `@Transactional(readOnly = true)`
`previewSharedFile(...)` is marked `@Transactional(readOnly = true)`, which only applies to the **HTTP request's thread/transaction**. When `auditService.logEvent(...)` hops onto a **background thread** via `@Async`, that background thread runs `auditLogRepository.save(...)` in its **own fresh read-write transaction**—so the audit row saves cleanly without hurting read-only preview performance!

---

## Idea #12 — File 5: `FileService.java` (Async Audit Events for `FILE_UPLOAD` & `FILE_DELETE`)

### 1. Core Concept
Every upload and deletion is a critical security/compliance event:
- **`FILE_UPLOAD`**: Logs `user.getId()`, `savedFile.getId()`, filename, byte size, and whether CAS deduplication hit (`deduplicated=true/false`).
- **`FILE_DELETE`**: Logs `user.getId()`, `fileId`, filename, and whether the physical CAS blob was purged (`reference_count == 0`). Note that `audit_logs.file_id` has **no foreign key**, so the audit row survives even after `user_files` is deleted!

### 2. Why Pass `user.getId()` and `fileId` Instead of Entities?
Because `@Async` runs on a **separate background thread** *after* the main HTTP transaction may have committed and closed its Hibernate `Session`. Passing simple immutable values (`UUID`, `String`) avoids `LazyInitializationException` on background threads!

---

## Idea #12 — File 6: `AdminController.java` (`GET /api/v1/admin/audit-logs`)

### 1. Core Concept
`AuditService` already has `getAllLogs(Pageable pageable)` written and ready! By injecting `AuditService` into `AdminController` (which is already locked to `ROLE_ADMIN` in `SecurityConfig.java`), admins can inspect the paginated security audit trail directly over REST (`GET /api/v1/admin/audit-logs?page=0&size=20`) without needing `psql`.

### 2. Why `@PageableDefault(size = 20, sort = "timestamp", direction = Sort.Direction.DESC)`?
- Never return an unbounded `List<AuditLog>`! If `audit_logs` grows to 5 million rows, `SELECT * FROM audit_logs` would crash the server with `OutOfMemoryError`.
- `Pageable` enforces `LIMIT 20 OFFSET ...` inside PostgreSQL, sorted newest-first!

---

## Idea #28 — File 1: `V3__add_idempotency_keys.sql` (Flyway Migration for Retry-Safe Uploads)

### 1. Core Concept & Real-World Analogy
Think of **`idempotency_keys`** like a **coat-check ticket ledger**:
- Every time a client uploads a file with an `Idempotency-Key: <uuid>` header, we record `(user_id, idempotency_key) -> file_id` in PostgreSQL inside the **exact same transaction** as the upload.
- If the network drops and the phone retries with the same `Idempotency-Key`, we look it up and return the original `UploadResponse` without creating a second file or double-charging quota!

### 2. Why Every Column & Constraint Matters
| SQL Line | Meaning & Purpose |
| :--- | :--- |
| `user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE` | Ties the key to a specific user; deleting the user cleans up their keys. |
| `file_id UUID NOT NULL REFERENCES user_files(id) ON DELETE CASCADE` | Points directly to the created `UserFile`. If the user later deletes that file, `ON DELETE CASCADE` removes the idempotency record cleanly so they can reuse or clean up freely. |
| `deduplicated BOOLEAN NOT NULL` | Remembers whether the original upload was a CAS deduplication hit, so retries return the **exact same** `UploadResponse`. |
| `CONSTRAINT uq_idempotency_user_key UNIQUE (user_id, idempotency_key)` | **Critical concurrency guard!** Even if two identical retry requests arrive at the exact same millisecond, PostgreSQL enforces uniqueness per user and prevents double uploads. |

---

## Idea #28 — File 2: `IdempotencyKey.java` & `IdempotencyKeyRepository.java`

### 1. What These Two Files Do as a Whole (The Big Picture)
In `V3__add_idempotency_keys.sql`, we created the **`idempotency_keys` table** inside PostgreSQL.  
Remember: **PostgreSQL only speaks SQL, and Java only speaks Objects.**  
These two files are the bridge between your Java code (`FileService`) and that PostgreSQL table:

1. **`IdempotencyKey.java` (The Data Blueprint / `@Entity`)**:  
   Represents **one row** of the `idempotency_keys` table as a Java object. Every time Alice uploads a file with `Idempotency-Key: abc-123`, Java creates one `IdempotencyKey` object and saves it as a row in PostgreSQL.
2. **`IdempotencyKeyRepository.java` (The Database Messenger / `JpaRepository`)**:  
   Is the **search & save interface** that lets `FileService` ask PostgreSQL: *"Has Alice already sent key `abc-123`?"*—without writing any SQL or JDBC boilerplate yourself!

### 2. Real-World Analogy (The Coat-Check Claim Ticket)
Imagine checking your bag at a hotel:
- **`IdempotencyKey` (The Claim Ticket)**: A paper card with 4 fields written on it:
  - Who checked it in (`user`)
  - Ticket number (`idempotencyKey`, e.g., `"upload-991"`)
  - Which locker holds the bag (`file`)
  - Whether it was deduplicated (`deduplicated`)
- **`IdempotencyKeyRepository` (The Desk Clerk)**: Looks up ticket `"upload-991"` under your name (`findByUserIdAndIdempotencyKey`). If found, the clerk hands back your exact original receipt instead of charging you for a second locker!

```text
FileService receives upload + Idempotency-Key: "abc-123"
        │
        ▼
IdempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId, "abc-123")
  │   (Spring Data JPA translates method name -> SELECT * FROM idempotency_keys WHERE user_id=? AND idempotency_key=?)
  ├── Optional.isPresent() ──► Reads existing IdempotencyKey.getFile() & .isDeduplicated()
  │                            Returns original UploadResponse (0 disk writes, 0 extra quota!)
  └── Optional.isEmpty()   ──► Saves file normally, then builds new IdempotencyKey(...)
                               and calls idempotencyKeyRepository.save(key)
```

---

### 3. Line-by-Line & Annotation Breakdown of `IdempotencyKey.java`

| Annotation / Field | What It Is & Why It Is Written That Way |
| :--- | :--- |
| **`@Entity`** | Tells Hibernate: *"This Java class is NOT just a plain POJO—it maps directly to a database table."* |
| **`@Table(name = "idempotency_keys", uniqueConstraints = ...)`** | Links this class to the exact `idempotency_keys` table created in `V3`. The `@UniqueConstraint` mirrors PostgreSQL's `UNIQUE (user_id, idempotency_key)` constraint so JPA metadata matches the SQL schema 1-to-1. |
| **`@Getter`, `@Setter`, `@NoArgsConstructor`, `@AllArgsConstructor`, `@Builder`** | **Lombok annotations**: Generate getters/setters, an empty constructor (**required by JPA/Hibernate** to instantiate objects via reflection when reading rows from PostgreSQL!), an all-args constructor, and `.builder()` syntax at compile time. |
| **`@Id` + `@GeneratedValue(strategy = GenerationType.UUID)`** | Marks `id` as the Primary Key and tells Hibernate to auto-generate a random UUID in Java before `INSERT`. `updatable = false` guarantees the primary key can never be overwritten. |
| **`@ManyToOne(fetch = FetchType.LAZY)` (`user` and `file`)** | Many `IdempotencyKey` rows can belong to one `User` (or one `UserFile`). **`LAZY`** is crucial: when Hibernate loads an `IdempotencyKey` row, it does **not** immediately run extra `SELECT` queries for `users` and `user_files` unless your code actually calls `.getFile()` or `.getUser()` (**avoids wasted DB queries / N+1 overhead!**). |
| **`@JoinColumn(name = "user_id", nullable = false)`** | Tells Hibernate which foreign-key column in `idempotency_keys` holds the link to `users.id` (and `file_id` for `user_files.id`). |
| **`@Column(name = "idempotency_key", nullable = false, length = 128)`** | Maps `idempotencyKey` (camelCase in Java) to `idempotency_key` (snake_case in PostgreSQL), disallowing `NULL` and matching `VARCHAR(128)`. |
| **`private boolean deduplicated;`** | Stores `true` or `false` from the original upload. Why? If Alice's first upload was deduplicated (`bytesSaved = 5MB`), and her phone retries due to Wi-Fi drop, returning `UploadResponse.of(file, key.isDeduplicated())` preserves the exact original response! |
| **`@CreationTimestamp`** | Tells Hibernate to automatically stamp `createdAt = Instant.now()` when the row is first inserted (`updatable = false` keeps it immutable). |

---

### 4. Line-by-Line Breakdown of `IdempotencyKeyRepository.java`

| Element | What It Is & How Spring Boot Processes It Under the Hood |
| :--- | :--- |
| **`@Repository`** | Marks this interface as a Spring Data persistence bean (and enables automatic translation of low-level SQL exceptions into Spring's `DataAccessException` hierarchy). |
| **`extends JpaRepository<IdempotencyKey, UUID>`** | Gives you `save()`, `findById()`, `delete()`, `count()`, etc. **for free**! The two generic types mean: `<EntityClass, PrimaryKeyType>`. |
| **`Optional<IdempotencyKey> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);`** | **Spring Data JPA Derived Query**: You write **zero SQL**! At startup, Spring parses the method name (`findBy` + `User.id` + `And` + `IdempotencyKey`) and automatically generates:<br>`SELECT * FROM idempotency_keys WHERE user_id = ? AND idempotency_key = ?`<br>Returning **`Optional<IdempotencyKey>`** forces the caller (`FileService`) to safely handle the "not found" case (`Optional.empty()`) without risking a `NullPointerException`. |

---

## Idea #28 — File 3: `FileContentRepository.java` (Atomic `UPSERT` + Pessimistic Row Lock)

### 1. What This File Does as a Whole (The Big Picture)
Previously, `FileContentRepository` only had simple read methods (`findBySha256Hash`, `existsBySha256Hash`). Those worked fine when 1 user uploaded at a time—**but** broke under concurrency when two users uploaded or deleted the **same** file hash simultaneously.

In File 3, we add **two concurrency-safe PostgreSQL operations** directly to `FileContentRepository`:
1. **`upsertAndReturnRefCount(...)`**: Atomically inserts a new physical blob (`reference_count = 1`) **OR** increments `reference_count + 1` if another thread beat us to it—all in **one single PostgreSQL SQL command**!
2. **`findByIdForUpdate(...)`**: Locks a specific `file_contents` row with `SELECT ... FOR UPDATE` (`PESSIMISTIC_WRITE`) during file deletion so a concurrent upload can never race with `reference_count == 0` physical deletion!

### 2. Real-World Analogy (Single-Line Turnstile vs. Paper Count)
- **Old Way (`findBySha256Hash` + `save`)**: Two ticket checkers count people entering a stadium on separate clipboards—both see `1`, both add `1`, and both write `2` (Lost Update!).
- **New Way (`upsertAndReturnRefCount`)**: One **mechanical turnstile** inside PostgreSQL that clicks `+1` for every person and immediately tells you what number you got (`1` = you're the first person; `2+` = someone was already here!).
- **`findByIdForUpdate` (`FOR UPDATE`)**: Putting a temporary **"LOCKED — DO NOT ENTER"** sign on that single turnstile while checking if the stadium is empty (`reference_count == 0`) before turning off the lights (`storageService.delete`).

```text
Two threads upload the EXACT same new file at millisecond T=0:
  Thread A -> upsertAndReturnRefCount(...) -> PostgreSQL inserts row, returns 1  (deduplicated = false)
  Thread B -> upsertAndReturnRefCount(...) -> PostgreSQL hits ON CONFLICT,
                                              atomically runs reference_count + 1, returns 2 (deduplicated = true!)
Result: ZERO crashes, ZERO lost updates, exact refCount = 2!
```

### 3. Detailed Line-by-Line & Annotation Breakdown

| Element / SQL Clause | What It Is & How Spring Boot / PostgreSQL Processes It |
| :--- | :--- |
| **`nativeQuery = true`** | Tells Spring Data JPA: *"Do NOT parse this as JPQL (Java entity names); send this exact raw PostgreSQL SQL straight to PostgreSQL!"* Why? Because **`ON CONFLICT ... DO UPDATE ... RETURNING`** is a PostgreSQL-specific feature that standard JPQL does not support. |
| **Java Text Block `""" ... """`** | Modern Java multi-line string syntax—keeps complex SQL clean and readable without `+` concatenation or `\n` escapes. |
| **`ON CONFLICT (sha256_hash) DO UPDATE SET reference_count = file_contents.reference_count + 1`** | If `sha256_hash` is **new**, PostgreSQL inserts `reference_count = 1`. If another thread *already* inserted it (even 1 microsecond earlier!), PostgreSQL catches the unique index conflict, waits for that row lock, and atomically executes `+ 1` on the latest committed value! |
| **`RETURNING reference_count`** | PostgreSQL returns the **resulting** `reference_count` (`Integer`) from that same SQL statement! Notice that because it returns a row, we don't need `@Modifying`—and `FileService` immediately knows `deduplicated = (refCount > 1)`! |
| **`@Param("id")`**, **`@Param("sha256Hash")`**, etc. | Binds each Java method parameter to the matching `:name` placeholder in the SQL/JPQL query safely (preventing SQL injection). |
| **`@Lock(LockModeType.PESSIMISTIC_WRITE)`** | Tells Hibernate to append **`FOR UPDATE`** to the generated SQL (`SELECT ... FROM file_contents WHERE id = ? FOR UPDATE`). PostgreSQL locks *only that one row* until `@Transactional` commits or rolls back—blocking other threads touching the **same** blob while leaving all **other** files 100% unblocked! |

---

## Idea #28 — File 4: `FileService.java` (Idempotent Retries + Race-Free Atomic CAS Upload & Locked Delete)

### 1. What This File Change Does as a Whole (The Big Picture)
`FileService.java` is the **brain** of our file vault. Before this change, `uploadFile` and `deleteFile` worked only when requests arrived one at a time. Now `FileService` handles **two real-world distributed systems problems** cleanly:
1. **Network Retry Safety (`Idempotency-Key`)**: If a client retries an upload with the same `Idempotency-Key`, `FileService` detects it immediately and returns the **original** `UploadResponse` without re-hashing, re-writing, or double-charging quota.
2. **Concurrent Upload & Delete Safety**: Replaces the racy Java `findBySha256Hash` + `if/else` + `incrementRefCount()` with PostgreSQL's atomic **`upsertAndReturnRefCount(...)`** on upload, and locks `FileContent` via **`findByIdForUpdate(...)`** (`SELECT ... FOR UPDATE`) during `deleteFile(...)`.

### 2. Why Calling `upsertAndReturnRefCount(...)` BEFORE `storageService.store(...)` Is Genius
```text
Thread A & Thread B both upload brand-new invoice.pdf at T=0:

  Thread A calls upsertAndReturnRefCount(...)
    ├── PostgreSQL acquires index lock on sha256_hash
    ├── Inserts row (refCount = 1), returns 1 -> deduplicated = false
    └── Writes bytes to disk via storageService.store(...) -> commits!

  Thread B calls upsertAndReturnRefCount(...) at the exact same millisecond:
    ├── PostgreSQL sees Thread A's uncommitted insert on sha256_hash
    ├── PAUSES Thread B briefly until Thread A commits!
    ├── Thread A commits -> Thread B runs DO UPDATE (refCount = 2), returns 2 -> deduplicated = true
    └── Thread B skips disk write completely (blob is ALREADY safely on disk!)
```
- Notice: **If `storageService.store(...)` fails with an exception**, `@Transactional` automatically rolls back Thread A's `INSERT`!
- Notice also: keeping the 3-arg `uploadFile(username, file, folderId)` delegating to the 4-arg `uploadFile(..., null)` keeps **100% backward compatibility**!

### 3. Why `findByIdForUpdate(contentId)` Inside `deleteFile(...)`
Calling `fileContentRepository.findByIdForUpdate(contentId)` issues `SELECT ... FROM file_contents WHERE id = ? FOR UPDATE`, locking that single `file_contents` row until `deleteFile(...)` commits. That guarantees a concurrent upload cannot increment `reference_count` at the exact same moment `deleteFile(...)` sees `reference_count == 0` and unlinks the physical file from disk!

---

## Idea #28 — File 5: `FileController.java` (`@RequestHeader(value = "Idempotency-Key", required = false)`)

### 1. Core Concept
The controller is the **HTTP Entry Door**. Adding `@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey` to `uploadFile(...)` lets clients optionally attach a retry key in the HTTP header without breaking any existing callers (because `required = false` defaults to `null` when omitted!).

### 2. Why Put `Idempotency-Key` in an HTTP Header Instead of the Multipart Body?
1. **Standard REST Convention** (used by Stripe, PayPal, and AWS): Request payloads describe *what* you are uploading; HTTP headers carry *transport/retry metadata*!
2. **Easy Proxy/Gateway Inspection**: API gateways and filters can inspect `Idempotency-Key` without parsing a 50 MB multipart file stream.

---

## Idea #17 — File 1: `docker-compose.yml` (Adding `redis:7-alpine`)

### 1. Core Concept & Real-World Analogy
Right now, `docker-compose.yml` only starts **1 container** (`filevault-postgres`).
Adding **`redis:7-alpine`** gives your Spring Boot app a **second specialized helper container**:
- **PostgreSQL** = Your permanent filing cabinet on disk (ACID tables, foreign keys, migrations).
- **Redis** = Your ultra-fast whiteboard in RAM (cached stats + shared Bucket4j rate-limit buckets across multiple app servers).

### 2. Line-by-Line Breakdown
| YAML Setting | What It Does & Why It Matters |
| :--- | :--- |
| `image: redis:7-alpine` | Lightweight (~30 MB) official Redis 7 image on Alpine Linux. |
| `container_name: filevault-redis` | Gives the container a clean, predictable name (just like `filevault-postgres`). |
| `ports: - "6379:6379"` | Exposes Redis's standard port `6379` to `localhost:6379` so Spring Boot can connect. |
| `command: ["redis-server", "--appendonly", "yes"]` | Enables AOF persistence so cached keys/buckets survive a quick container restart if needed. |
| `healthcheck: redis-cli ping` | Docker verifies Redis actually responds `PONG` before marking the container `healthy`. |

---

## Idea #17 — File 2: `pom.xml` & `application.yaml` (Wiring Spring Data Redis & Bucket4j Lettuce)

### 1. What These Two Files Do as a Whole
- **`filevault/pom.xml`** downloads the Java libraries Spring Boot needs to talk to Redis:
  1. `spring-boot-starter-data-redis`: Gives Spring Cache (`@Cacheable`/`@CacheEvict`), `RedisCacheManager`, and the **Lettuce** async/non-blocking Redis driver.
  2. `bucket4j_jdk17-lettuce` (`8.10.1`): Bridges Bucket4j's token-bucket math directly onto Lettuce so rate-limit buckets live in Redis instead of JVM RAM. *(Replacing `bucket4j-core` avoids duplicate core classes on the classpath!)*
- **`application.yaml`** tells Spring Boot where the Redis server lives (`localhost:6379`) and sets a fast `2s` command timeout so a Redis hiccup never hangs Tomcat threads forever.

### 2. Why Lettuce Over Jedis?
- **Jedis**: Blocking I/O; not thread-safe on a single connection (requires pooling).
- **Lettuce** *(Spring Boot's default)*: Built on **Netty** non-blocking I/O—one connection is thread-safe across hundreds of Tomcat threads!

---

## Idea #17 — File 3: `RedisConfig.java` (Spring Cache JSON Config + Bucket4j Lettuce `ProxyManager`)

### 1. What This File Does as a Whole (The Big Picture)
`RedisConfig.java` is the **central Redis wiring hub** for your Spring Boot app. It configures **two** production-grade beans:
1. **`RedisCacheConfiguration` (for `@Cacheable` / `@CacheEvict`)**:
   - Sets a **60-second TTL** (`Duration.ofSeconds(60)`) so cached stats never stay stale forever even if an eviction is missed.
   - Configures **JSON serialization** (`GenericJacksonJsonRedisSerializer` / `RedisSerializationContext`) instead of ugly unreadable Java binary serialization (`JdkSerializationRedisSerializer`), so you can inspect cached values directly in `redis-cli`!
2. **`ProxyManager<String>` (for Bucket4j Distributed Rate Limiting)**:
   - Opens one thread-safe Lettuce connection (`RedisClient` $\rightarrow$ `StatefulRedisConnection<String, byte[]>`) to `localhost:6379` and hands it to Bucket4j's `LettuceBasedProxyManager`.
   - Sets `ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(...)` so Redis **automatically deletes** inactive IP buckets after their refill window—zero memory leaks!

### 2. Why `RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE)`?
Bucket4j stores each key as a readable UTF-8 string (e.g., `"user:alice"` or `"ip:127.0.0.1"`), while storing the bucket's internal token state as compact raw `byte[]` for maximum speed in Lua scripts!

### 3. Why `destroyMethod = "shutdown"`?
When Spring Boot stops (`Ctrl+C`), calling `shutdown()` on `RedisClient` cleanly closes Netty event-loop threads and TCP sockets to Redis without leaking connections!

---

## Idea #17 — File 4: `RateLimitService.java` (Upgrading `ConcurrentHashMap` to Redis `ProxyManager`)

### 1. What This Change Does as a Whole
Before: `RateLimitService` stored every user/IP's `Bucket` inside a local JVM `ConcurrentHashMap`.
Now: `RateLimitService` delegates bucket storage to **`ProxyManager<String>`** (configured in `RedisConfig.java`):
- `proxyManager.builder().build(key, this::createBucketConfiguration)` returns a **distributed `Bucket`** whose state lives inside **Redis**, not JVM RAM!
- **Zero changes needed in `RateLimitFilter.java`**: Because Redis-backed `Bucket` implements the exact same `io.github.bucket4j.Bucket` interface, `RateLimitFilter` keeps calling `rateLimitService.tryConsume(clientKey)` unchanged!

### 2. Why `Supplier<BucketConfiguration>` (`this::createBucketConfiguration`)?
`proxyManager.builder().build(key, supplier)` **only** calls `createBucketConfiguration()` if Redis doesn't already have a bucket for `key`—or when initializing it lazily—avoiding wasted object allocations on every single HTTP request!

---

## Idea #17 — File 5: `AdminService.java` & `FileService.java` (`@Cacheable` + `@CacheEvict`)

### 1. Core Concept (Cache-Aside + Cache Invalidation)
- **`@Cacheable("systemStats")`** on `AdminService.getSystemStorageStats()`:
  1. First call (**Cache Miss**): Runs the 4 PostgreSQL queries, stores the JSON result in Redis under key `systemStats::SimpleKey []` with a **60-second TTL** (`RedisConfig`), and returns it.
  2. Next call within 60s (**Cache Hit**): Spring's Cache AOP proxy reads JSON directly from Redis in `< 1 ms` and **skips the database completely**!
- **`@CacheEvict(value = "systemStats", allEntries = true)`** on `FileService.uploadFile(...)`, `FileService.deleteFile(...)`, and `AdminService.deleteAnyFile(...)`:
  - Whenever any user uploads or deletes a file, Spring immediately deletes the stale `systemStats` key from Redis **after** the method succeeds—so the admin dashboard never shows stale file counts!

### 2. Why `sync = true` Is Helpful (Cache Stampede Defense)
Adding `@Cacheable(value = "systemStats", sync = true)` ensures that if the 60s TTL expires and 100 admins refresh at the exact same millisecond, **only 1 thread** queries PostgreSQL while the other 99 wait for the newly cached Redis value!

---

## Idea #27 — File 1 (Only File!): `ShareController.java` (`ETag` + `304 Not Modified` + `immutable`)

### 1. Core Concept
When `GET /api/v1/shares/public/{fileId}/download` runs:
1. We grab `String sha256 = download.metadata().getContent().getSha256Hash();`.
2. We build `CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable()` (emits `Cache-Control: max-age=31536000, public, immutable`).
3. We call Spring's **`webRequest.checkNotModified(sha256)`**:
   - Automatically inspects the incoming `If-None-Match` header (handling quotes and comma-separated ETags).
   - If it matches `sha256` $\rightarrow$ returns **`304 Not Modified`** with **0 bytes** in the body!
   - If it doesn't match (first download) $\rightarrow$ streams the file (`200 OK`) with `ETag: "<sha256>"` so the browser caches it for next time!
