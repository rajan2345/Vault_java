# C06: View-Only Multi-Media Content Previewer (`inline` + HTTP `206 Partial Content`)

> **Course Type**: Core
> **Navigation**: [Back to Study Guide](../filevault/guide.md) | Prerequisites: [C04](./C04-stateless-jwt-rbac.md) | Next: Back to [Study Guide](../filevault/guide.md)
> **Maps To**: B6 | [Q8–Q11 in Interview Q&A](../filevault/interview-qa.md#q8-why-resourceregion-and-http-206-partial-content-instead-of-byte-or-base64-json)

---

## Lesson Focus
Understand how Secure File Vault enables **Google Drive-style view-only multi-media previews** (images, GIFs, PDFs, audio, video, and text) for the file owner, `PUBLIC` files, and `READ`/`DOWNLOAD` shares—while streaming audio/video in **1 MB `ResourceRegion` chunks**, blocking **Stored XSS** MIME types, and keeping JWTs out of URLs.

---

## Call Chain & Responsibilities

```text
viewer.html (fetch() + Authorization: Bearer <jwt>)
  └── GET /api/v1/shares/{fileId}/preview  [optional Range: bytes=start-end]
        ├── JwtAuthenticationFilter  (validates Bearer JWT)
        ├── RateLimitFilter          (bypasses /viewer.html; throttles /preview)
        ├── ShareController.previewSharedFile()
        │     ├── ShareService.previewSharedFile() [@Transactional(readOnly = true)]
        │     │     ├── Allows: isOwner || PUBLIC || READ || DOWNLOAD share
        │     │     ├── Normalizes actualMimeType (strips "; charset=...")
        │     │     ├── Rejects BLOCKED_PREVIEW_MIME_TYPES -> 403 Forbidden
        │     │     └── Loads lazy UrlResource (downloadCount NOT incremented!)
        │     └── buildPreviewResponse()
        │           ├── Content-Disposition: inline
        │           ├── X-Content-Type-Options: nosniff
        │           ├── Cache-Control: no-store
        │           ├── Accept-Ranges: bytes
        │           └── video/* or audio/* with Range -> 206 Partial Content (ResourceRegion, max 1 MB)
        └── viewer.html renders via textContent (<pre>) or Blob URL (<img>/<video>/<audio>/<iframe>)
```

---

## Source Code Walkthrough

1. **Preview Authorization & XSS Blocklist** — `filevault/src/main/java/com/filevault/modules/share/service/ShareService.java`:
   - `BLOCKED_PREVIEW_MIME_TYPES` (`L44`): Immutable `Set.of(...)` blocking `text/html`, `application/xhtml+xml`, `image/svg+xml`, `application/javascript`, `text/javascript`, `application/x-msdownload`, `application/x-sh`, `application/x-executable`.
   - `previewSharedFile(...)` (`L315`): Annotated `@Transactional(readOnly = true)` because previewing does **not** increment `downloadCount`. Normalizes `actualMimeType` before `BLOCKED_PREVIEW_MIME_TYPES.contains(normalizedMime)` (`L338`) so parameters like `text/html; charset=utf-8` cannot bypass the check.

2. **Inline Headers & Byte-Range Streaming** — `filevault/src/main/java/com/filevault/modules/share/controller/ShareController.java`:
   - `PREVIEW_CHUNK_SIZE_BYTES = 1024L * 1024L` (`L61` — 1 MB cap per slice).
   - `previewSharedFile(...)` (`L179–L184`): Reads incoming `HttpHeaders` and delegates to `buildPreviewResponse(preview, requestHeaders)` (`L249`).
   - Caps range length via `Math.min(PREVIEW_CHUNK_SIZE_BYTES, end - start + 1)` (`L269`) and returns `HttpStatus.PARTIAL_CONTENT` (`206`) with `ResourceRegion`, which Spring's `ResourceRegionHttpMessageConverter` converts into `Content-Range` streaming automatically.

3. **Static Viewer Access** — `SecurityConfig.java` (`L102`) & `RateLimitFilter.java` (`L89`):
   - Both permit `/viewer.html` because loading a static HTML shell in a browser tab sends no `Authorization` header. All data calls to `/api/v1/shares/{fileId}/preview` remain JWT-protected.

4. **Built-In Viewer** — `filevault/src/main/resources/static/viewer.html`:
   - Uses `fetch()` with `Authorization: Bearer <jwt>` so tokens never appear in URLs, calls `URL.revokeObjectURL(...)` to prevent browser RAM leaks, uses `pre.textContent` (never `innerHTML`) for text/JSON/XML, and hides casual download buttons (`controlsList="nodownload"`, `draggable = false`, `#toolbar=0`).

---

## Mechanisms, Trade-Offs & Boundaries

- **Tech-Stack Trade-Off — `ResourceRegion` vs `byte[]` / Base64**: `byte[]` buffers entire 50 MB videos in JVM heap per request; Base64 adds +33% payload bloat. `ResourceRegion` streams at most 1 MB directly from disk.
- **Tech-Stack Trade-Off — `fetch()` + `Blob` URL vs `?token=<jwt>`**: Query-string JWTs leak into browser history, server access logs, and `Referer` headers.
- **Honest Boundary — `res.blob()` vs True Player Streaming**: While the backend supports HTTP `206` byte-range seeking (verified via `curl -H "Range: bytes=0-1023"`), `viewer.html`'s `res.blob()` currently downloads the full response into browser RAM before playing. For multi-GB videos, real platforms switch to short-lived signed URLs or `HttpOnly` cookies so `<video src="...">` itself issues `Range` requests.
- **Honest Boundary — "No-Download" Is UX, Not DRM**: Any media a browser displays can be screenshotted or captured in DevTools; high-compliance documents require server-side rasterization and dynamic watermarks (`IDEA #23`).

---

## What You Must Understand
- Why `Content-Disposition: inline` vs `attachment` controls browser rendering vs Save-As download.
- Why `image/svg+xml` and `text/html` can cause **Stored XSS** when served inline on the app's own origin.
- Why `X-Content-Type-Options: nosniff` and `Cache-Control: no-store` protect previews on shared devices.
- Why `previewSharedFile` uses `@Transactional(readOnly = true)`.

## What You Must Remember
- **Chunk cap**: `PREVIEW_CHUNK_SIZE_BYTES = 1 MB` (`Math.min(PREVIEW_CHUNK_SIZE_BYTES, end - start + 1)`).
- **Security headers**: `Content-Disposition: inline`, `X-Content-Type-Options: nosniff`, `Cache-Control: no-store`, `Accept-Ranges: bytes`.
- **DOM safety**: `pre.textContent` (never `innerHTML`), `URL.revokeObjectURL(...)` on preview switch.
- **Interview Q&A**: Review [Q8–Q11](../filevault/interview-qa.md#q8-why-resourceregion-and-http-206-partial-content-instead-of-byte-or-base64-json).
