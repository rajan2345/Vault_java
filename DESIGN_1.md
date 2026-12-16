# 📐 Design & Trade-Offs (Part 1): Feature Deep-Dives

> 📌 **Purpose**: Permanent, beginner-friendly **Phase A System Design, Trade-Offs & Under-the-Hood Internals** reference for features built from [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md).

---

## Feature #1: View-Only Multi-Media Content Previewer (`IDEA #1`)

### 1. The Problem & Real-World Analogy
Right now in [ShareService.java](file:///home/rzn/Projects/filevault_java/filevault/src/main/java/com/filevault/modules/share/service/ShareService.java), `SharePermission` has two levels:
- **`READ`**: Lets Bob see the file name and size in `GET /api/v1/shares/shared-with-me`, **but** calling `/download` throws `403 Forbidden`.
- **`DOWNLOAD`**: Lets Bob download the raw file onto his hard drive (`Content-Disposition: attachment`).

**Real-World Analogy (Museum Glass Case vs. Gift Shop)**:
- `READ` today is like only reading the museum catalog—you can't even look at the painting!
- `DOWNLOAD` is like buying the painting and taking it home.
- **What we are building**: The **Museum Glass Case**—Bob can look at text, images, GIFs, PDFs, audio, and video right inside the browser tab/viewer, without a "Save As" download prompt!

---

### 2. API & Security Contract

- **New Endpoint**: `GET /api/v1/shares/{fileId}/preview`
- **Authorization Rules**:
  - Allowed: **Owner**, **`FileVisibility.PUBLIC`**, **`SharePermission.READ`**, or **`SharePermission.DOWNLOAD`**.
  - Denied (`403 Forbidden`): Anyone without a share grant on a non-public file (prevents IDOR attacks).
  - Counter rule: **Does NOT increment `downloadCount`** (previewing is not downloading).
- **MIME-Type Behavior (using Apache Tika's verified `actualMimeType`)**:
  1. **Dangerous / Active Content $\rightarrow$ `403 Forbidden`**:
     - `text/html`, `application/xhtml+xml`, `image/svg+xml`, `application/javascript`, `application/x-msdownload`, `application/x-sh`, etc.
  2. **Images, GIFs, PDFs, Text/JSON (`image/*` except SVG, `application/pdf`, `text/*`, `application/json`) $\rightarrow$ `200 OK` Inline Stream**:
     - `Content-Disposition: inline; filename="..."`
  3. **Audio & Video (`audio/*`, `video/*`) $\rightarrow$ `206 Partial Content` (`Range` Streaming)**:
     - If the browser sends `Range: bytes=0-1048575`, return **`206 Partial Content`** with a **`ResourceRegion`** chunk + `Accept-Ranges: bytes` + `Content-Range`.
     - If no `Range` header is sent, return the first chunk (or stream) with `Accept-Ranges: bytes` so `<video>`/`<audio>` players know seeking is supported!
- **Built-In Google Drive-Style Viewer (`src/main/resources/static/viewer.html`)**:
  - Publicly served static page (`SecurityConfig` permits `/viewer.html`).
  - Fetches `/api/v1/shares/{fileId}/preview` with `Authorization: Bearer <jwt>`, converts the response into an in-memory `Blob` URL (`URL.createObjectURL(blob)`), and renders `<img>`, `<video controlsList="nodownload">`, `<audio controlsList="nodownload">`, `<iframe>` (PDF), or `<pre>` (Text/JSON).

---

### 3. Design & Tech-Stack Trade-Offs ("Why This Over That?")

| Decision | Chosen Approach | Rejected Alternative | Why (SDE-1 Interview Answer) |
| :--- | :--- | :--- | :--- |
| **How to tell browser "view, don't save"** | `ContentDisposition.inline()` | `ContentDisposition.attachment()` or Base64 JSON | `attachment` forces a Save-As dialog. Base64 inside JSON inflates size by **+33%** and forces full RAM buffering. `inline` streams raw binary bytes natively. |
| **How to stream video/audio** | Spring **`ResourceRegion`** + `HttpRange` (`206 Partial Content`) | Returning `byte[]` or full `200 OK` every time | `byte[]` loads an entire 50 MB video into JVM heap per user (`OutOfMemoryError`). Without `206`, `<video>` cannot jump to 0:45 without downloading the whole file first. |
| **How `viewer.html` sends JWT** | `fetch()` with `Authorization: Bearer` $\rightarrow$ `URL.createObjectURL(blob)` | Putting JWT in URL query string (`?token=...`) | URL query tokens leak into browser history, server access logs, and `Referer` headers. Sending JWT in `Authorization` via `fetch()` keeps tokens out of URLs. |
| **How to handle SVG & HTML** | **Block** `image/svg+xml` and `text/html` on inline preview | Allow all `image/*` and `text/*` blindly | SVG is XML that can contain `<script>` tags; serving it `inline` on your own origin (`localhost:8080`) executes attacker JS (**Stored XSS**)! |

---

### 4. Under-the-Hood Internals (How Spring Boot & Browsers Process This)

1. **What `ResourceRegionHttpMessageConverter` Does Inside Spring MVC**:
   ```text
   Browser sends:  GET /api/v1/shares/{id}/preview
                   Range: bytes=0-1048575
         │
         ▼
   ShareController parses HttpHeaders.getRange() -> HttpRange
         │
         ▼
   Creates ResourceRegion(resource, start=0, count=1MB)
         │
         ▼
   Spring's ResourceRegionHttpMessageConverter writes:
     HTTP/1.1 206 Partial Content
     Accept-Ranges: bytes
     Content-Range: bytes 0-1048575/5242880
     Content-Length: 1048576
     (streams ONLY that 1 MB slice from disk!)
   ```
2. **Security Headers Explained**:
   - `X-Content-Type-Options: nosniff`: Stops Chrome from ignoring `Content-Type: text/plain` and executing a disguised file as HTML/JS.
   - `Cache-Control: no-store`: Prevents confidential previews from being saved in the browser's local disk cache after closing the tab.
3. **Honest Security Reality Check**:
   - "No-Download" on the web is a **UX & policy control** (it stops casual Save-As downloads and disables download buttons), **not unbreakable DRM**—a user can always screenshot or inspect DevTools. Ultra-sensitive enterprise docs use server-side page rasterization + dynamic watermarks (`IDEA #23`).

---

## Feature #2: Expiring Share Links + Live `@EnableAsync` Audit Trail (`IDEA #12`)

### 1. The Problem & Real-World Analogy
Today, two real gaps exist in the codebase:
1. **Forever Shares**: Once Alice shares a file with Bob, Bob keeps access *forever* until Alice remembers to manually revoke it.
2. **Dormant Async Audit Trail**: `AuditService.logEvent(...)` is annotated `@Async`, **but** `FilevaultApplication` lacks `@EnableAsync` and `AuditService` is not yet injected into `ShareService` or `FileService`!

**Real-World Analogy (Visitor Badge With Expiration Date + Security Sign-In Book)**:
- Adding `expires_at` gives every share grant a **visitor badge expiration timestamp**—at `expires_at`, the door automatically stops opening (`410 Gone`) even if Alice forgets to ask for the badge back.
- Adding `@EnableAsync` + calling `AuditService.logEvent(...)` switches on the **lobby CCTV/sign-in desk** so every upload, share, preview, download, and delete is recorded on a **background worker thread** without slowing down the user's API response!

### 2. Database & API Design
- **New Flyway Migration**: `V2__add_share_expiry.sql` (never edit `V1__initial_schema.sql` once applied!):
  - `ALTER TABLE file_shares ADD COLUMN expires_at TIMESTAMP WITH TIME ZONE NULL;`
  - `CREATE INDEX idx_file_shares_expires_at ON file_shares(expires_at) WHERE expires_at IS NOT NULL;` *(partial index — keeps index tiny!)*
- **DTO & Entity**:
  - `FileShare.expiresAt` (`Instant`) + `isExpired()` helper (`expiresAt != null && Instant.now().isAfter(expiresAt)`).
  - `ShareRequest.expiresAt` (optional `@Future`).
  - `ShareSummary` exposes `expiresAt`.
- **Enforcement**:
  - Both `ShareService.downloadSharedFile` and `ShareService.previewSharedFile` reject expired shares with **HTTP `410 Gone`**.
  - `ShareService.listSharedWithMe` filters out expired shares cleanly so recipients don't see dead links.
- **Audit Wiring & Admin Endpoint**:
  - `FilevaultApplication`: add `@EnableAsync`.
  - `ShareService`: log `FILE_SHARE`, `FILE_SHARE_REVOKE`, `FILE_PREVIEW`, `FILE_DOWNLOAD`.
  - `FileService`: log `FILE_UPLOAD`, `FILE_DELETE`.
  - `AdminController`: add `GET /api/v1/admin/audit-logs` (paginated, newest first).

### 3. Design & Tech-Stack Trade-Offs ("Why This Over That?")
| Decision | Chosen Approach | Rejected Alternative | Why (SDE-1 Interview Answer) |
| :--- | :--- | :--- | :--- |
| **Schema Change** | New **`V2__add_share_expiry.sql`** | Editing `V1__initial_schema.sql` | Flyway checksums `V1` in `flyway_schema_history`; editing an already-applied migration crashes app startup and breaks production rollouts! |
| **Expiry Check Strategy** | **Lazy read-time check** (`expiresAt != null && now.isAfter(expiresAt)`) + **partial index** | Relying *only* on a cron job every hour | Cron jobs leave an expiration gap (a share expired at 10:01 stays accessible until 11:00!). Checking at read time guarantees **exact-second enforcement**. |
| **HTTP Status for Expired Share** | **`410 Gone`** | `404 Not Found` or `500` | Per RFC 9110, `410 Gone` tells clients *"this access grant existed previously and has expired"*—clearer for frontends & debugging. |
| **Audit Threading** | Spring **`@EnableAsync` + `@Async`** | Synchronous DB `INSERT` inside request | Audit logging is non-critical side-effect I/O; offloading it to a background thread pool keeps user API latency low and isolates audit DB failures. |

### 4. Under-the-Hood Internals
1. **Why `@Async` Does NOTHING Without `@EnableAsync`**:
   - `@Async` relies on **Spring AOP Proxies**. When `@EnableAsync` is present, Spring wraps `AuditService` in a dynamic proxy that intercepts `logEvent(...)` and submits it as a `Runnable` to a `TaskExecutor` thread pool (`SimpleAsyncTaskExecutor` / `ThreadPoolTaskExecutor`). Without `@EnableAsync`, the proxy is never created and `logEvent(...)` executes **synchronously** on the Tomcat HTTP thread!
2. **Classic Spring Self-Invocation Trap (`this.logEvent(...)`)**:
   - Notice in `AuditService.java` line 80–82, the 3-arg overload calls `logEvent(userId, action, null, details, null)` directly (`this.logEvent(...)`). Because both are annotated `@Async`, callers from *outside* `AuditService` (`ShareService`, `FileService`) hit the proxy properly and run asynchronously!
3. **Why Partial Index (`WHERE expires_at IS NOT NULL`)**:
   - In PostgreSQL, if 80% of shares never expire (`NULL`), a partial index only indexes the 20% of rows that *do* have an expiration timestamp—saving disk space and making future expiry-cleanup jobs lightning fast!
