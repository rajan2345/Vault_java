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
