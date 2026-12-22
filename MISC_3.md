# Secure File Vault: Technical Questions & Architectural Archive (Part 4)

> 📌 *Continuation of archived `MISC*.md` files. Preserves chat questions, architectural clarifications, and deep technical explanations for Tiers 1–6.*

---

Q-1: Where do "Under-the-Hood Internals" go—should I create a separate file for them, or are they already covered inside our existing files?

### No Extra File Needed — They Live in Two Clear Places

Creating another separate file just for internals would scatter your study material and add unnecessary clutter. Instead, under-the-hood internals are cleanly split between two existing files based on *level*:

| Level of Detail | Where It Lives | Example (for Idea #1) |
| :--- | :--- | :--- |
| **1. Architecture & Request-Pipeline Internals** *(Phase A)* | **[DESIGN_1.md](file:///home/rzn/Projects/filevault_java/DESIGN_1.md)** | How `ResourceRegionHttpMessageConverter` turns a `Range` header into `206 Partial Content`, why `nosniff` + blocking `image/svg+xml` stops Stored XSS, and how `fetch()` + `Blob` URLs avoid leaking JWTs in query strings. |
| **2. Code, Annotation & Syntax Internals** *(Phase B)* | **[NOTES_6.md](file:///home/rzn/Projects/filevault_java/NOTES_6.md)** | Line-by-line breakdown of every method, annotation (`@Transactional(readOnly = true)`, `HttpRange`, `ContentDisposition.inline()`), and Spring/Hibernate execution inside each Java file. |
| **3. Quick Tech-Stack Comparison** | **[TECH_STACK.md](file:///home/rzn/Projects/filevault_java/TECH_STACK.md)** | Concise *"Why X over Y?"* tables + 1-line interview pitches. |

*(And whenever you have a specific deep-dive question like "How does Tomcat stream bytes without OOM?", it gets archived right here in `MISC_3.md`!)*

---

Q-2: Provide 5 Google-style (XYZ) resume bullets tailored specifically for the Sapiens Associate Software Engineer JD (`Associate Software Engineer.pdf`), leveraging both implemented Secure File Vault features and strategic upcoming features from `IDEA.md`.

### Why These 5 Bullets Match Sapiens + Google's XYZ Formula
- **Google's XYZ Formula**: *Accomplished **[X]** as measured by **[Y]**, by doing **[Z]**.*
- **Sapiens JD Priorities**:
  1. Cloud-native **Java / REST APIs / SQL / HTML-JS** feature building
  2. **System design & API contracts**
  3. **Security-by-design & threat modeling** (plus **insurance / financial compliance**)
  4. **CI/CD automation**
  5. **Automated unit, integration & component testing**

### 5 Tailored Resume Bullets (Copy-Paste Ready)

1. **Deduplicated REST Backend & API Architecture (`Core + IDEA #3`)**
   > Architected a multi-user SaaS file-vault REST API using **Java 27, Spring Boot, Spring Data JPA, and PostgreSQL**, separating logical metadata from SHA-256 content-addressable blobs (`ON DELETE RESTRICT` + reference counting) to eliminate **100% of duplicate physical storage writes** across identical uploads while keeping storage providers decoupled behind a `StorageService` interface for S3/presigned-URL migration.

2. **Threat-Modeled API Security & Media Streaming (`Core + IDEA #1`)**
   > Hardened upload and sharing endpoints against file spoofing, IDOR, XSS, and burst abuse by engineering a stateless **JWT/BCrypt** security chain, an **8 KB streaming Apache Tika** magic-byte detector, a **Bucket4j** token-bucket rate limiter (`429` + `Retry-After`), and an inline **HTTP `206 Partial Content` (`ResourceRegion`)** preview pipeline blocking SVG/HTML XSS payloads for an HTML/JS viewer.

3. **Compliance-Grade Auditability & Zero-Retention Workflows (`Core + IDEA #12, #23, #24`)** *(Insurance / FinTech Fit!)*
   > Built non-repudiation security telemetry and document-integrity primitives using **Flyway** versioned SQL migrations, hash-chained `audit_logs`, signed SHA-256 integrity receipts, and expiring zero-retention KYC dropzone controls—aligning data traceability with financial and insurance compliance baselines.

4. **SQL Optimization, OOP Exception Handling & Dynamic Search (`Core`)**
   > Engineered type-safe dynamic multi-criteria search (`filename`, MIME, size, date ranges) and structured **RFC 7807** API error contracts across **15+ REST endpoints** using **JPA `Specification`**, PostgreSQL composite indexes, `Pageable` pagination, and centralized `@RestControllerAdvice` exception handling.

5. **Automated Quality Engineering & CI/CD Pipeline (`IDEA #20`)**
   > Enforced build integrity and regression safety across every commit by automating **Maven** compilation, **JUnit 5 / Mockito** unit suites, **Testcontainers (PostgreSQL + Flyway)** integration tests, and **SAST/dependency checks** inside a **GitHub Actions** CI/CD pipeline.

*(Implementation Status Check: Bullets 1 and 4 are mostly implemented today; Bullet 2 finishes with Idea #1; Bullet 3 builds on `AuditService` via Idea #12/#23/#24; Bullet 5 requires Idea #20—build Idea #1 and Idea #20 right away before sending out your resume so every claim is 100% verifiable in an interview!)*

---

Q-3: Compress those 5 Sapiens-tailored Google XYZ resume bullets to 2–3 lines max per bullet without losing any technical substance.

1. **Cloud-Native Backend Architecture & CAS Storage (`Core + IDEA #3`)**
   - Architected a Java 27 / Spring Boot REST API with PostgreSQL (`ON DELETE RESTRICT` + SHA-256 CAS reference counting), eliminating **100% of duplicate physical writes** behind a `StorageService` interface ready for S3 presigned URLs.

2. **Threat-Modeled API Security & Streaming Media (`Core + IDEA #1`)**
   - Secured **15+ REST endpoints** against spoofing, IDOR, XSS, and bursts using stateless JWT/BCrypt, an **8 KB Apache Tika** magic-byte detector, Bucket4j `429` rate limiting, and `206 Partial Content` inline media streaming for an HTML/JS viewer.

3. **Compliance Auditability & Zero-Retention Integrity (`Core + IDEA #12, #23, #24`)**
   - Engineered compliance-grade traceability via **Flyway** SQL migrations, hash-chained `audit_logs`, HMAC-signed SHA-256 integrity receipts, and expiring zero-retention KYC dropzones for full-lifecycle insurance/fintech data accountability.

4. **Dynamic SQL Filtering & Centralized Exception Handling (`Core`)**
   - Built SQL-injection-safe multi-criteria file search and **RFC 7807** error contracts using **JPA `Specification`**, composite PostgreSQL indexes, DB-level `Pageable` pagination, and `@RestControllerAdvice`.

5. **Automated Quality Engineering & CI/CD Pipeline (`IDEA #20`)**
   - Enforced release integrity across commits via a **GitHub Actions CI/CD** pipeline running Maven builds, **JUnit 5 / Mockito** unit suites, **Testcontainers (PostgreSQL + Flyway)** integration tests, and SAST scans.

---

Q-4: In Idea #1 (`ShareService.previewSharedFile`): (1) Can the file owner also preview their own files without downloading, and shouldn't `/api/v1/files/{id}/preview` exist too? (2) Why does `previewSharedFile` return `FileDownload` and `Resource` if previewing is supposed to avoid downloading? (3) Are previews blocked/locked for `text/html`, `image/svg+xml`, JavaScript, and executable MIME types—and why?

### 1. Can the File Owner Preview Their Own Files Too?
- **Yes—already allowed inside `ShareService.previewSharedFile`!**
  Look at these lines:
  ```java
  boolean isOwner = userFile.getUser().getId().equals(requester.getId());
  if (!isOwner && !isPublic) { ... }
  ```
  When the owner calls `previewSharedFile`, `isOwner` is `true`, so they can preview their own `PRIVATE` files even if never shared.
- **Even cleaner REST ergonomics**: We can also expose **`GET /api/v1/files/{id}/preview`** in `FileController` (or keep `/api/v1/shares/{fileId}/preview` for both owner & recipients) so an owner browsing their own vault doesn't have to call `/shares/...`!

### 2. Why Does `previewSharedFile` Return `FileDownload` and `Resource`? (Isn't `Resource` Downloaded Content?)
1. **`FileDownload` is just a Java carrier record (a data box), NOT an HTTP download action**:
   In `FileService.java`, `public record FileDownload(UserFile metadata, Resource resource)` simply bundles two things together:
   - `metadata` (`UserFile` — filename, `actualMimeType`, file size)
   - `resource` (`UrlResource` — a lazy stream handle pointing to `./storage/ab/cd/...` on disk)
   We reused `FileDownload` to avoid creating an identical duplicate record (though renaming it `FileStream` would be semantically cleaner!).
2. **Every browser preview MUST send bytes over HTTP**:
   A browser cannot display pixels, play audio/video, or render a PDF unless the bytes travel over the network from server to browser RAM. `UrlResource` does **not** load the file into server heap memory and does **not** force a disk save—it acts like a **straw** streaming bytes on demand.
3. **What actually controls "View in Browser" vs. "Save to Downloads Folder"?**
   The **`Content-Disposition` HTTP header** set in the Controller:
   - `Content-Disposition: attachment` $\rightarrow$ Browser triggers "Save As" and writes to your `Downloads/` folder.
   - `Content-Disposition: inline` (+ `Accept-Ranges: bytes` / `206 Partial Content` for audio & video) $\rightarrow$ Browser renders the content directly inside the viewer tab without prompting to save!

### 3. Why Are `text/html`, `image/svg+xml`, JS, and Executables Blocked (`403`) on Preview?
- Yes, those 8 MIME types (`text/html`, `application/xhtml+xml`, `image/svg+xml`, `application/javascript`, `text/javascript`, `application/x-msdownload`, `application/x-sh`, `application/x-executable`) are **intentionally blocked (`403 Forbidden`)** from **`inline` rendering**—not "locked", rather rejected for safety:
  - **Stored XSS Risk (`text/html`, `image/svg+xml`, `.xhtml`)**: Unlike PNG/JPG, SVG is XML that can hold `<script>...</script>`. Serving uploaded HTML or SVG with `Content-Disposition: inline` on your origin (`localhost:8080`) causes Chrome to **execute the attacker's JavaScript** with access to the victim's JWT/session!
  - **Executables (`.exe`, `.sh`)**: Browsers cannot render binary executables inline.
- **Google Drive / GitHub Code-Viewing Alternative (Optional Enhancement)**:
  If you want users to view `.html` or `.js` **source code** safely (seeing `<html>...</html>` as readable text without running scripts), the server can rewrite the response `Content-Type` to **`text/plain; charset=utf-8`** alongside `X-Content-Type-Options: nosniff` so Chrome prints the source text literally! Otherwise, keeping them in `BLOCKED_PREVIEW_MIME_TYPES` blocks inline preview cleanly (`403`), while authorized `DOWNLOAD` still works.

---

Q-5: Can PDFs be previewed inline since they contain text, and is PDF preview already implemented in my project today?

### 1. Can PDFs Be Previewed Inline?
- **Yes, 100%!** `application/pdf` is **not** in `BLOCKED_PREVIEW_MIME_TYPES`.
- When the server returns **`Content-Type: application/pdf`** + **`Content-Disposition: inline; filename="..."`** (plus `X-Content-Type-Options: nosniff` and `Cache-Control: no-store`), modern browsers (Chrome, Firefox, Edge, Safari) use their **built-in PDF viewer** to render all text, pages, and images directly inside the tab or inside an `<iframe>` in `viewer.html` (we can even append `#toolbar=0` to hide the browser's download/print toolbar as a UX control!).
- *(Security Interview Note: Malicious PDFs can sometimes embed `/JavaScript` or `/Launch` actions. That's a separate Content Disarm & Reconstruction defense planned in `IDEA #25` — Deep Polyglot Threat Firewall & PDF Sanitizer.)*

### 2. Is PDF Preview Implemented in My Project Right Now?
- **Not yet.** Right now, both `FileController.downloadFile` and `ShareController.downloadSharedFile` send `Content-Disposition: attachment` (which forces a Save-As download).
- PDF inline preview works as soon as we finish writing **Idea #1**:
  1. `ShareService.java` *(File 1 — given in chat, waiting for you to apply)*
  2. `ShareController.java` *(File 2 — `GET /api/v1/shares/{fileId}/preview` returning `Content-Disposition: inline`)*
  3. `SecurityConfig.java` + `RateLimitFilter.java` *(allow `/viewer.html`)*
  4. `src/main/resources/static/viewer.html` *(Google Drive-style popup/tab viewer rendering PDFs inside `<iframe>`)*

---

Q-6: What is the meaning of `X-Content-Type-Options` and why is its value `nosniff`? And does `headers.setCacheControl("no-store")` set the browser cache header to `no-store`?

### 1. `X-Content-Type-Options: nosniff`
- **The Problem (MIME Sniffing)**: Historically, browsers tried to be "helpful" by peeking inside a file's bytes and *ignoring* the server's `Content-Type` header. For example, if a user uploaded a file served as `text/plain` that started with `<html><script>...</script></html>`, older browsers could "sniff" it as HTML and execute the attacker's JavaScript (**XSS**)!
- **What `nosniff` Does**: It is a strict security order to the browser:
  > *"Obey the exact `Content-Type` header I sent (verified by Apache Tika). Never guess or execute this content as another type (like HTML/JS)."*
- **Analogy**: Like stamping a box **"PAPER ONLY — DO NOT TREAT AS FOOD"**.

### 2. `headers.setCacheControl("no-store")`
- **Yes!** Spring writes the HTTP response header: **`Cache-Control: no-store`**.
- **Important Interview Distinction (`no-cache` vs `no-store`)**:
  - **`no-cache`**: Browser *may* store a copy on disk, but must ask the server to revalidate it before showing it again.
  - **`no-store`** *(what we use)*: Strictest rule—neither the browser nor any proxy/CDN may write any copy of the preview to disk cache. Ideal for sensitive documents viewed on shared devices.

---

Q-7: How does Authentication & JWT actually work in Secure File Vault from login to every protected request?

### 1. Real-World Analogy: The Airport Boarding Pass
- **Without JWT (Username + Password on every request)**: Like showing your passport and answering security questions at the bathroom door, coffee shop, and boarding gate every 5 minutes.
- **With Traditional Sessions (`JSESSIONID`)**: The airline writes your name in a giant paper notebook at Gate 1 (`HttpSession` in RAM) and gives you ticket `#42`. Every gate must call Gate 1 to check notebook `#42`.
- **With Stateless JWT (What we use)**: After checking your password *once* at `/login`, the server prints a **tamper-proof boarding pass** (`eyJhbGci...`) signed with a **secret stamp (HMAC key)** that only the server knows. From then on, *any* server instance can verify your stamp mathematically—zero session table needed!

### 2. What Is Inside a JWT? (`HEADER.PAYLOAD.SIGNATURE`)
A JWT is just 3 Base64-encoded strings separated by dots (`.`):
1. **Header**: Signing algorithm (`{"alg": "HS256", "typ": "JWT"}`).
2. **Payload (Claims)**: Public facts like `{"sub": "alice", "iat": ..., "exp": ...}`. *(Never put passwords or secrets inside—anyone can decode Base64!)*
3. **Signature**: `HMAC_SHA256(Header + "." + Payload, SECRET_KEY)`. If an attacker edits `"sub": "alice"` to `"sub": "admin"`, the signature won't match and the server immediately rejects it!

### 3. The Two Exact Flows in Secure File Vault

#### Flow A — Login (`POST /api/v1/auth/login`)
```text
Client sends { usernameOrEmail, password }
        │
        ▼
AuthService -> AuthenticationManager -> DaoAuthenticationProvider
  1. Loads user row from PostgreSQL via CustomUserDetailsService
  2. Compares typed password against BCrypt hash in `users.password_hash`
        │
        ├── Wrong password -> 401 Unauthorized
        └── Correct password -> JwtTokenProvider signs JWT with SECRET_KEY
                             -> Returns { accessToken: "eyJhbGci..." }
```

#### Flow B — Every Protected Request (e.g., `GET /api/v1/shares/{id}/preview`)
```text
Client sends header:  Authorization: Bearer eyJhbGci...
        │
        ▼
1. JwtAuthenticationFilter (runs BEFORE controllers!)
   - Extracts token after "Bearer "
   - Calls tokenProvider.validateToken(jwt)  [checks HMAC signature & expiry]
   - Loads UserDetails (username + ROLE_USER/ROLE_ADMIN)
   - Saves Authentication object into SecurityContextHolder (for THIS request only!)
        │
        ▼
2. RateLimitFilter
   - Reads SecurityContextHolder -> throttles by "user:alice"
        │
        ▼
3. SecurityConfig route matchers
   - /api/v1/admin/** requires ROLE_ADMIN
   - All other protected routes require authenticated()
        │
        ▼
4. Controller receives `Authentication authentication`
   - Calls shareService.previewSharedFile(authentication.getName(), fileId)
   - When the HTTP response finishes, SecurityContextHolder is wiped clean!
```

### 4. Why "Stateless"?
- Spring Security is configured with `SessionCreationPolicy.STATELESS`.
- The server remembers **nothing** about logged-in users between requests. If you hit `GET /preview` *without* the `Authorization: Bearer ...` header—even 1 second after logging in—the server treats you as a complete stranger (`401`/`403`)!

---

Q-8: When I paste `http://localhost:8080/api/v1/shares/<id>/preview` into Chrome's address bar, why does it say "Access denied", and how do real apps solve this?

### 1. Why the Browser Address Bar Gets Denied (`403`)
- Your instinct is **100% right**: pasting a URL directly into Chrome sends a plain `GET` request with **no `Authorization: Bearer <jwt>` header**, so Spring Security's filter chain rejects it immediately!
- (Also make sure you paste the *actual UUID* printed by `echo $JPG_ID`, not the literal text `$JPG_ID`!)

### 2. How to See the Preview in Chrome Right Now
Use **`http://localhost:8080/viewer.html`** (which we built in Idea #1 File 4!):
1. In your terminal (`fish`), print the actual values:
   - `echo $JPG_ID`
   - `echo $ALICE_TOKEN`
2. Open **`http://localhost:8080/viewer.html`** in Chrome.
3. Paste the UUID + JWT (without the word `Bearer`) and click **Load Preview**.
   `viewer.html` uses JavaScript `fetch()` to attach `Authorization: Bearer <jwt>`, receives `200 OK`, and renders the JPG/MP4/MP3/PDF/TXT right inside the browser!

### 3. How Production Apps (Google Drive / S3) Let You Open a Preview URL Directly
Three industry patterns:
1. **Short-Lived Signed Preview URL** (S3 / Google Drive): Generate a temporary, scoped URL (`/preview?expires=...&sig=...`) valid for 30–60 seconds—**never** putting your real account JWT in the URL.
2. **`HttpOnly; Secure; SameSite` Cookie**: Browsers attach cookies automatically on address-bar `GET`, `<img>`, and `<video>` requests (requires CSRF protection).
3. **`fetch()` + `Blob` URL** *(what `viewer.html` uses)*: Keeps your JWT out of URLs/logs/history and avoids CSRF completely.

---

Q-12: Audit the entire project for Caching and other core Backend Engineering concepts—what is already applied (with concrete examples), and what is still missing?

### Part 1: Caching & Core Backend Concepts ALREADY Applied in FileVault

| Concept | Exact Place in Your Code | Real Example & How It Works |
| :--- | :--- | :--- |
| **1. In-Memory Cache (`ConcurrentHashMap`)** | `RateLimitService.java` (`buckets.computeIfAbsent`) | Caches each caller's Bucket4j `Bucket` in RAM (`"user:alice"` / `"ip:127.0.0.1"`) so we don't allocate a new bucket on every HTTP request. *(Limitation: single-JVM only, no TTL eviction.)* |
| **2. Connection Pooling (HikariCP)** | `application.yaml` (`maximum-pool-size: 10`) | Keeps 10 warm TCP connections to PostgreSQL open in a pool so requests borrow a connection in microseconds instead of doing slow TCP+SSL+auth handshakes on every query. |
| **3. Hibernate 1st-Level Cache + `flush()`** | `FileService.deleteFile()` (`flush()` before `delete(content)`) | Hibernate caches entities inside the current `@Transactional` session. Deleting `user_files` calls `flush()` first so PostgreSQL sees the child delete before `ON DELETE RESTRICT` checks `file_contents`. |
| **4. Explicit HTTP Cache Opt-Out (`no-store`)** | `ShareController.buildPreviewResponse()` | Sets `Cache-Control: no-store` so browsers/proxies **never** save private file previews onto disk cache. |
| **5. Content-Addressable Storage (CAS) + Hex Sharding** | `FileService.uploadFile()` + `LocalStorageServiceImpl.store()` | Deduplicates identical SHA-256 blobs (`reference_count`) and shards directories (`ab/cd/<sha256>`) across $256 \times 256$ buckets to avoid single-folder OS slowdowns. |
| **6. Streaming I/O (`mark`/`reset` & `ResourceRegion`)** | `MimeTypeDetector.java` + `ShareController.java` | Inspects magic bytes in an **8 KB** window and streams `audio/*`/`video/*` in **1 MB** `206 Partial Content` slices so JVM heap stays flat under concurrency. |
| **7. Servlet Filter Chain & AOP Proxies** | `SecurityConfig.java`, `RateLimitFilter.java`, `@EnableAsync` | Runs JWT auth $\rightarrow$ rate limit *before* MVC controllers, and uses Spring AOP proxies to run `AuditService` on background threads. |
| **8. Versioned Schema Evolution & Partial Indexes** | `V1__initial_schema.sql`, `V2__add_share_expiry.sql` | Flyway tracks checksums; `V2` adds a PostgreSQL partial index (`WHERE expires_at IS NOT NULL`) to keep index size tiny. |

### Part 2: Missing Backend Concepts (Now Tracked in `IDEA.md`!)
1. **Distributed Metadata Caching (`@Cacheable` / Redis Cache-Aside + `@CacheEvict`)** $\rightarrow$ **`IDEA #17`** *(cache hot user profiles, quotas, and `AdminService` stats across multiple app instances with TTL eviction).*
2. **HTTP Conditional Caching (`ETag` + `304 Not Modified` + `immutable`)** $\rightarrow$ **`IDEA #27`** *(newly added!)*
3. **CAS Concurrency Race Handling & `Idempotency-Key` Retries** $\rightarrow$ **`IDEA #28`** *(newly added!)*
4. **Automated Testing Pyramid (`JUnit 5`, `Mockito`, `Testcontainers`) & CI/CD** $\rightarrow$ **`IDEA #20`**
5. **Transactional Outbox / Message Queues / Dead-Letter Queues** $\rightarrow$ **`IDEA #7` & `IDEA #16`**

---

Q-13: Do I already have Redis in this project, or is it something we will add later?

- **Not yet in the running project**: Right now, [docker-compose.yml](file:///home/rzn/Projects/filevault_java/docker-compose.yml) only runs `postgres:16-alpine`, and `RateLimitService.java` uses an in-memory `ConcurrentHashMap<String, Bucket>`.
- **Yes, it's planned for implementation in `IDEA.md`**:
  - **`IDEA #17`**: Add Redis (`redis:7-alpine` in `docker-compose.yml` + `spring-boot-starter-data-redis`) for **Distributed Metadata Caching (`@Cacheable` / `@CacheEvict`)** and **Distributed Bucket4j Rate Limiting**.
  - **`IDEA #10`**: JWT Blacklist / Refresh Token storage in Redis.
  - **`IDEA #7`**: Optional Redis Streams async worker queue.

---

Q-14: Why do we put `Idempotency-Key` on `POST /upload` and NOT on `DELETE /files/{id}`? Can a retry delete two files? And what happens during simultaneous `DELETE` requests on the same file or shared CAS blob?

### 1. Why `Idempotency-Key` Is for `POST`, Not `DELETE`
- **`POST /api/v1/files/upload` is NOT naturally idempotent**: Every `POST` generates a brand-new `UUID` and charges quota again—so retrying a dropped `POST` without `Idempotency-Key` would create a second file or fail with `409`.
- **`DELETE /api/v1/files/{id}` IS naturally idempotent by UUID**: The URL targets **one exact UUID** (`{id}`), never a filename. Even if a client retries `DELETE /files/74e00e42-...` 10 times, it can **never** delete a second file!

### 2. What Happens on Two Simultaneous `DELETE` Requests on the **Same** `fileId`?
Suppose Thread 1 and Thread 2 both call `DELETE /api/v1/files/74e00e42-...` at the exact same millisecond:
1. Thread 1 runs `userFileRepository.delete(userFile); userFileRepository.flush();`, refunds quota once, decrements `reference_count`, and commits.
2. Thread 2 runs `userFileRepository.delete(userFile); userFileRepository.flush();` $\rightarrow$ PostgreSQL executes `DELETE FROM user_files WHERE id = ?` and returns **`0` rows affected**!
3. Hibernate immediately throws **`StaleObjectStateException` / `OptimisticLockingFailureException`**, rolling back Thread 2's transaction cleanly so **quota is NOT double-refunded** and **`reference_count` is NOT double-decremented**! *(Even better: you can catch `ObjectOptimisticLockingFailureException` in `GlobalExceptionHandler` to return a clean `404`/`409` instead of `500`.)*

### 3. What Happens on Two Simultaneous `DELETE`s of **Different** Users' Copies Sharing One CAS Blob?
Suppose Alice deletes `A` and Bob deletes `B` (both pointing to `content_id = X` with `reference_count = 2`) at the exact same millisecond:
- `findByIdForUpdate(contentId)` issues **`SELECT ... FROM file_contents WHERE id = ? FOR UPDATE`**.
- PostgreSQL **serializes** Alice and Bob on that single `file_contents` row:
  - Alice decrements `2 -> 1` and commits.
  - Bob wakes up, reads the committed `1`, decrements `1 -> 0`, and unlinks the physical file once—**zero race conditions!**

---

Q-15: Can I learn and build real features using **Spring AI** inside Secure File Vault? What features fit best?

### Yes — Secure File Vault Is an Ideal Project for Spring AI!
Because you already store PDFs, text, and metadata in **PostgreSQL**, Spring AI plugs in cleanly (using **free local Ollama** or **Gemini/OpenAI** via `ChatClient` + `EmbeddingModel` + **`pgvector`** inside your existing PostgreSQL container):

1. **AI Semantic Search & "Ask Your Vault" RAG (`pgvector` + Spring AI `QuestionAnswerAdvisor`)**:
   - Extract text from uploaded PDFs/TXT on `@Async` background threads, chunk them with Spring AI `TokenTextSplitter`, store vector embeddings in PostgreSQL (`pgvector`), and let users ask *"Summarize my rental contract"* or *"Find invoices over \$500"*—strictly scoped to `user_id` so Alice never searches Bob's files!
2. **Auto-Tagging on Upload (Upgrades `IDEA #13`)**:
   - Automatically generate 3–5 `file_tags` (`#tax`, `#resume`, `#medical`) using Spring AI Structured Output (`BeanOutputConverter`) right after upload!
3. **Zero-Trust AI/RAG Firewall (`IDEA #22`)**:
   - Combine PII pseudonymization (`Client_Alpha_1`) with Spring AI `ChatClient` so LLMs reason over sensitive files without ever seeing real PII.

---

Q-9: Give me a simple, non-technical big-picture summary of what I am actually building in Idea #12 before diving into the tech details.

### The 2 Things You Are Building (Product View)

1. **Auto-Expiring File Shares (Like Temporary Google Drive / WhatsApp View Links)**
   - **Before**: When Alice shares a file with Bob, Bob can access it **forever** unless Alice remembers to manually revoke it.
   - **After**: When sharing, Alice can optionally set an expiration time (e.g., *"expires in 1 hour"* or *"expires tomorrow at 5 PM"*).
     - Before expiry $\rightarrow$ Bob previews/downloads normally (`200 OK`).
     - After expiry $\rightarrow$ The share disappears from Bob's *Shared With Me* list, and trying to open it directly returns **"Link Expired (`410 Gone`)"**—automatically, zero manual cleanup needed!

2. **Real Activity Security Camera ("Audit Log") Switched On**
   - **Before**: The `audit_logs` table and `AuditService` exist in your project, **but nothing is actually recording events** (like a security camera bolted to the wall without being plugged into power!).
   - **After**: Every time someone **uploads**, **deletes**, **shares**, **revokes**, **previews**, or **downloads** a file, a background worker quietly writes a permanent record (*who did what, which file, when*) into `audit_logs`—without slowing down the user. Admins can view the live timeline at `GET /api/v1/admin/audit-logs`.

---

Q-10: Why is a Flyway database migration (`V2__add_share_expiry.sql`) needed here if this feature is just logging events and checking timestamps?

### 1. Two Separate Features — Only One Needs a New Column!
- **Audit Logging (`audit_logs` table)**: **Already exists** in `V1__initial_schema.sql`! Turning on `@EnableAsync` and calling `AuditService.logEvent(...)` needs **ZERO** database migration.
- **Expiring Share Links (`file_shares` table)**: Look at `file_shares` in `V1__initial_schema.sql` right now—it only has:
  `id | file_id | shared_with_user_id | permission | created_at`
  There is **NO column** to store *"when does this share expire?"* (`expires_at`)!

### 2. What "Migration" Means Here (It Does NOT Mean Moving Servers!)
- In backend engineering, a **schema migration** (Flyway `V2__...sql`) simply means **updating the structure of an existing table**—here, adding one nullable column (`expires_at`) and one partial index to `file_shares`—while **keeping all existing rows safe**!
- Existing shares automatically get `expires_at = NULL` (meaning "never expires").
- **Why not just edit `V1__initial_schema.sql`?**
  Because Flyway already ran `V1` and saved its checksum in `flyway_schema_history`. If you edit `V1`, Spring Boot crashes at startup with a checksum mismatch error! Adding `V2__add_share_expiry.sql` is the safe, production-grade way to evolve any live database.

---

Q-11: Why do we even need to think about `@Transactional(readOnly = true)` when calling `auditService.logEvent(...)`? Doesn't audit just log events regardless of the transaction?

### Because Writing an Audit Log IS a Database `INSERT`!
- In **PostgreSQL**, `@Transactional(readOnly = true)` forbids **any `INSERT`, `UPDATE`, or `DELETE`** inside that transaction.
- `auditService.logEvent(...)` executes `auditLogRepository.save(auditLog)` — which is an **`INSERT INTO audit_logs ...`**.
- **Without `@Async` (or if `@EnableAsync` is missing)**: `logEvent(...)` runs on the **exact same thread and transaction** as `previewSharedFile(...)` (`readOnly = true`). PostgreSQL rejects it with:
  `ERROR: cannot execute INSERT in a read-only transaction`!
- **With `@Async` + `@EnableAsync`**: Spring runs `logEvent(...)` on a **separate background thread**. Because Spring binds transactions per thread (`ThreadLocal`), the background thread does **not** inherit the HTTP thread's `readOnly = true` flag—it opens its own fresh **read-write** transaction and inserts the audit row cleanly!

### Extra Interview Bonus
Because `AuditService.logEvent(...)` catches exceptions in a `try/catch`, forgetting `@EnableAsync` would cause `previewSharedFile(...)` audit writes to **fail silently in logs** instead of saving to PostgreSQL!

---

Q-16: What does "stale" mean in `@CacheEvict` (does it delete user files?), and why do we have BOTH `@CacheEvict` AND a 60-second TTL in Redis?

### 1. "Stale" Does NOT Mean Deleting Any User Files!
- **"Stale" simply means OUTDATED!**
- **Scoreboard Whiteboard Analogy**:
  - Imagine Redis is a **scoreboard whiteboard** showing `Total Files = 5`.
  - 10 seconds later, Alice uploads a 6th file into PostgreSQL (real DB now has **`6`** files).
  - If we don't erase the whiteboard, Redis **still shows `5`**—that outdated number `5` is called **"stale data"**!
  - `@CacheEvict` **only erases the cached number from Redis RAM**—it NEVER touches or deletes any user's actual file in PostgreSQL or `./storage/`!

### 2. Why Have BOTH `@CacheEvict` AND a `60-Second TTL`?
| Mechanism | When It Runs | Why We Need It |
| :--- | :--- | :--- |
| **`@CacheEvict`** *(Event-Driven)* | **Immediately** when `uploadFile`, `deleteFile`, or `deleteAnyFile` finishes. | Keeps the admin dashboard **100% real-time**—the instant Alice uploads file #6, Redis is cleared so the next admin request recalculates `6`. |
| **`60-Second TTL`** *(Safety Net)* | Automatically **60 seconds** after writing to Redis. | If someone edits PostgreSQL directly via `psql`, or another microservice updates a row without calling `FileService`, Redis won't stay wrong forever—it self-heals within 60s! |

---

Q-17: Why does VS Code still show `Missing artifact com.bucket4j:bucket4j_jdk17-lettuce:jar:8.14.1` in `pom.xml` even though I changed it to `8.23.0` and `./mvnw spring-boot:run` works?

- **Stale IDE Cache**: VS Code's Java Language Server (`redhat.java`) caches the previous Maven dependency graph in memory and does not always re-run Maven resolution automatically after `pom.xml` edits.
- **Fix in VS Code**: Press `Ctrl+Shift+P` $\rightarrow$ run **`Java: Clean Java Language Server Workspace`** (or **`Java: Reload Projects`**) so the IDE re-reads `pom.xml` (`8.23.0`) from `~/.m2/repository/`.

---

Q-18: What is HTTP Conditional Caching (`ETag` + `304 Not Modified` + `immutable`), and is it important to build?

### 1. Plain-English Explanation (The Fingerprint Analogy)
Suppose Alice shares a **10 MB public PDF** (`PUBLIC`), and 1,000 people open that link twice:
- **Without `ETag`**: Every single reload reads **10 MB** from disk and sends **10 MB** over the network again (`200 OK`).
- **With `ETag` (`304 Not Modified`)**:
  1. On Download #1, Spring Boot sends the file's **SHA-256 hash** as an HTTP header: **`ETag: "a94a8fe5..."`**.
  2. On Download #2, the browser automatically sends **`If-None-Match: "a94a8fe5..."`**.
  3. Spring Boot checks if the file's hash still matches. If yes, it replies **`304 Not Modified`** with **0 bytes** in the body—skipping disk I/O and network transfer completely!

### 2. What About `Cache-Control: public, max-age=31536000, immutable`?
Tells browsers and CDNs (Cloudflare / CloudFront) they can cache public static blobs for 1 year without even re-checking—while keeping private/expiring `/preview` responses strict with `Cache-Control: no-store`.

### 3. Is It Important?
- **Yes—high ROI for 5 minutes of work!** You already have `sha256Hash` in `FileContent`, so it's literally **~10 lines in `ShareController.java`** and directly answers classic SDE-1 HTTP caching interview questions (`ETag` vs `Last-Modified`, `304 Not Modified`).

---

Q-19: How is HTTP Conditional Caching (`ETag` / `304`) different from the Redis Cache (`Idea #17`) we already built?

### They Cache at Completely Different Layers of the Internet!

```text
[ User's Browser / CDN ] ────(Internet)────► [ Spring Boot ] ──► [ Redis ] ──► [ PostgreSQL / Disk ]
        ▲                                                            ▲
  Idea #27 (ETag / 304)                                       Idea #17 (Redis)
  Lives on CLIENT / CDN!                                      Lives on BACKEND!
  Saves: 10 MB file transfer                                  Saves: 4 SQL queries
```

| Dimension | Redis Cache (`Idea #17`) | HTTP `ETag` + `304` (`Idea #27`) |
| :--- | :--- | :--- |
| **Where is the data stored?** | On **your server** (Redis RAM). | On the **user's browser / phone / CDN**! |
| **What does it cache?** | Small computed JSON (`StorageStatsResponse`, rate-limit buckets). Never 50 MB videos! | Whole downloaded **files** (10 MB PDFs, images, videos) on the user's device. |
| **What does it save?** | **PostgreSQL CPU & query time** (`< 1 ms` vs 4 SQL queries). | **Network bandwidth & disk I/O** (`304 Not Modified` sends **0 body bytes** over the internet!). |
| **Interview Takeaway** | Speeds up your backend when a request arrives. | Stops the server from re-sending 10 MB files the browser already has! |

