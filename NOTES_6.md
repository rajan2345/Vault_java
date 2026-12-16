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
