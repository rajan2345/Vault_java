# Spring Boot Through Building: Beginner's Comprehensive Project Guide (Part 2)

> ⚠️ **CRITICAL AGENT OPERATING DIRECTIVE**:
> - **DO NOT WRITE/CREATE/EDIT APPLICATION CODE FILES IN THE WORKSPACE.**
> - All application code, configuration snippets, SQL, and commands **MUST BE PROVIDED IN THE CHAT WINDOW ONLY** for manual review and insertion by the user.
> - The agent is strictly permitted to edit **ONLY** tracking and notes files: `ERROR_TRACKER.md`, `NOTES.md`, active notes overflow files (`NOTES_1.md`, etc.), `PRODUCTION_SETUP_GUIDE.md`, `PROGRESS_TRACKER.md`, and `PROJECT_BLUEPRINT_AND_CONCEPTS.md`.
> - Do not run execution/build commands autonomously.

> 📌 *Note: This document is the direct continuation of [NOTES.md](file:///home/rzn/Projects/filevault_java/NOTES.md). For Phase 1 (Steps 1–4) and earlier Phase 2 files (Steps 5–9), refer to NOTES.md.*

---

## 💡 Core Concept: Storage Quotas, Pre-Validation & Atomic Checks

### 1. The Real-World Problem: Storage Exhaustion

Imagine running an online cloud drive without storage quotas:
- A single user uploads 500 gigabytes of video.
- Your server's hard drive fills to 100%.
- The database crashes because PostgreSQL cannot write transaction logs (`WAL`).
- All other users are blocked and cannot save anything.

To prevent this "tragedy of the commons", production storage services enforce **per-user storage quotas** (our specification sets this to **10 MB default per user**).

```text
┌─────────────────────────────────────────────────────────────┐
│                      USER UPLOAD ATTEMPT                    │
│                 Incoming file: report.pdf (3 MB)            │
└──────────────────────────────┬──────────────────────────────┘
                               │
                               ▼
┌─────────────────────────────────────────────────────────────┐
│                 PRE-UPLOAD QUOTA CHECK                      │
│   current_used (8 MB) + incoming (3 MB) = 11 MB             │
│   Is 11 MB > quota_limit (10 MB)?                           │
└──────────────┬──────────────────────────────┬───────────────┘
               │ YES                          │ NO
               ▼                              ▼
┌──────────────────────────────┐ ┌───────────────────────────┐
│ REJECT IMMEDIATELY!          │ │ PROCEED WITH UPLOAD       │
│ Throw                        │ │ 1. Compute SHA-256 hash   │
│ StorageQuotaExceededException│ │ 2. Deduplicate or save    │
│ HTTP 400 Bad Request         │ │ 3. Update used_storage    │
└──────────────────────────────┘ └───────────────────────────┘
```

---

### 2. Pre-Validation: Why Check BEFORE Saving Bytes?

In naive beginner applications, developers often:
1. Stream the entire 50MB file to disk.
2. Calculate the file size.
3. Check if the user had quota.
4. If over quota, delete the file from disk and return an error.

**Why is this bad in production?**
- **Wasted Network Bandwidth**: The server spent 10 seconds downloading 50MB only to throw it away.
- **Wasted Disk I/O**: The disk performed thousands of write operations, causing disk wear and degrading performance for other users.
- **Denial of Service (DoS) vulnerability**: An attacker could flood the server with oversized uploads, forcing your server to waste CPU and I/O writing and deleting temporary files constantly.

**The Production Rule**: Always validate `used_storage + incoming_size <= quota` **before** writing a single byte to disk. If the user doesn't have enough quota, throw `StorageQuotaExceededException` immediately!

---

### 3. Does Deduplication Give Free Storage to Users?

In our Content-Addressable Storage (CAS) architecture:
- If User A and User B both upload the exact same 5 MB file, our server only writes **one** 5 MB copy to disk (saving physical hardware costs).
- **Does User B get this for free against their quota?**
  **NO.** In enterprise systems, logical quota is distinct from physical disk space:
  - User B's logical quota is still charged 5 MB because User B owns and manages a 5 MB file.
  - The deduplication savings benefit the **infrastructure owner** (less disk purchased, lower AWS/cloud bill), while preventing individual users from managing more data than their account tier permits.

---

### 4. Why Rich Diagnostic Fields Matter on the Exception

When an upload fails due to quota limits, a generic message like `"Upload failed"` is frustrating for users. 

By capturing:
- `quotaBytes` (e.g. 10,485,760 bytes = 10 MB)
- `usedStorageBytes` (e.g. 8,388,608 bytes = 8 MB)
- `attemptedFileSizeBytes` (e.g. 3,145,728 bytes = 3 MB)

Our exception can produce an actionable message:
> *"Storage quota exceeded. Quota: 10.00 MB, Currently Used: 8.00 MB, File Size: 3.00 MB. You need 1.00 MB more space."*

The frontend can display a clean progress bar showing exactly how much space is needed.

---

## 📁 File 10: `filevault/src/main/java/com/filevault/common/exception/StorageQuotaExceededException.java`

### What is this file?
A custom domain exception thrown whenever an upload would push a user's total stored file size beyond their allotted storage quota (`storage_quota_bytes`). It automatically maps to **`HttpStatus.BAD_REQUEST` (400)**.

### Line-by-Line Breakdown:

#### `package com.filevault.common.exception;`
- Placed in `common.exception` so both the file service and any future quota management service can throw it.

#### `public class StorageQuotaExceededException extends AppException`
- Extends our unified base class `AppException` (Step 8).
- Unchecked exception (`RuntimeException`) — no `throws` boilerplate needed in method signatures.

#### Class Fields:
- `private final long quotaBytes;` — The user's total quota limit.
- `private final long usedStorageBytes;` — How much the user has already consumed.
- `private final long attemptedFileSizeBytes;` — How large the incoming file is.
- Marked `final` for immutability.
- Lombok `@Getter` generates getters so controllers and error handlers can inspect the numeric values if needed.

#### Constructor 1: `StorageQuotaExceededException(String message)`
- Fallback constructor for general quota error messages.
- Defaults the numeric fields to `0`.
- Passes `HttpStatus.BAD_REQUEST` to `super()`.

#### Constructor 2: `StorageQuotaExceededException(long quotaBytes, long usedStorageBytes, long attemptedFileSizeBytes)`
- The primary production constructor.
- Computes how many additional bytes are needed: `(usedStorageBytes + attemptedFileSizeBytes) - quotaBytes`.
- Formats bytes into human-readable megabytes (MB) with two decimal places (`%.2f MB`).
- Builds a crystal-clear error message:
  `"Storage quota exceeded. Quota: 10.00 MB, Used: 8.50 MB, Attempted: 2.50 MB. Additional space required: 1.00 MB."`

---

## 💡 Core Concept: File Upload Security & Magic Byte Validation

### 1. The Trojan Horse Analogy: Why File Extensions Lie

Imagine a security guard at an office building. A visitor approaches wearing a doctor's lab coat, with a nametag that says *"Dr. Alice, Heart Surgeon"*. 
- A naive guard looks at the nametag and waves them into the operating room.
- A vigilant security guard asks for official cryptographic biometric credentials. Inside the doctor's bag, the guard finds a crowbar and lockpicks.

In file uploads, the **file extension** (`.pdf`, `.png`, `.jpg`) is just the visitor's nametag. Anyone can rename `trojan_virus.exe` to `annual_report.pdf` in two seconds.

```text
Attacker Machine:
  [ trojan_virus.exe ] ── (Rename to annual_report.pdf) ──> [ annual_report.pdf ]
                                                                   │
                                                                   ▼ HTTP POST
┌──────────────────────────────────────────────────────────────────────────────┐
│ Spring Boot Backend:                                                         │
│                                                                              │
│ 1. Multipart Header: Content-Type: "application/pdf"  (CLIENT CLAIM - LIED!)  │
│ 2. File Name:        "annual_report.pdf"              (EXTENSION - LIED!)     │
│                                                                              │
│ 3. Apache Tika Magic Byte Inspection:                                        │
│    Reads first 8 bytes: 0x4D 0x5A ("MZ" header - Windows Executable binary)  │
│    Actual Detected MIME: "application/x-dosexec"                             │
│                                                                              │
│ 4. DISCREPANCY DETECTED!                                                     │
│    Declared: "application/pdf" != Actual: "application/x-dosexec"            │
│    👉 THROW InvalidFileException (HTTP 400 Bad Request)                      │
│    👉 File is dropped immediately, ZERO bytes written to storage disk!       │
└──────────────────────────────────────────────────────────────────────────────┘
```

---

### 2. What Are "Magic Bytes"?

Every binary file specification dictates that the very beginning of the file (the header) must contain specific signature bytes identifying the file format:

| File Type | Expected Extension | Magic Bytes (Hexadecimal) | ASCII Representation |
| :--- | :--- | :--- | :--- |
| **PDF Document** | `.pdf` | `25 50 44 46` | `%PDF` |
| **PNG Image** | `.png` | `89 50 4E 47 0D 0A 1A 0A` | `.PNG....` |
| **JPEG Image** | `.jpg` / `.jpeg` | `FF D8 FF` | `ÿØÿ` |
| **ZIP / JAR / DOCX** | `.zip` / `.docx` | `50 4B 03 04` | `PK..` (Phil Katz) |
| **Executable (Binary)** | `.exe` / `.dll` | `4D 5A` | `MZ` (Mark Zbikowski) |

By reading the first few bytes of the file stream using **Apache Tika** (configured in Step 1 for this exact purpose), our server determines with mathematical certainty what the file actually is.

---

### 3. Categories of Invalid Files Handled

`InvalidFileException` protects against four distinct file integrity and security threats:

1. **MIME Type Masquerading**:
   The declared browser MIME type does not match the true binary magic bytes.
2. **Zero-Byte / Empty Files**:
   A user uploads a 0-byte file (`file.isEmpty()`). Empty files cannot produce meaningful content and waste database rows.
3. **Path Traversal Filenames**:
   A malicious file named `../../../../etc/passwd` or containing invalid control characters intended to escape the upload folder.
4. **Corrupted Stream**:
   The network connection dropped midway during the upload stream, corrupting the SHA-256 hash or payload.

---

## 📁 File 11: `filevault/src/main/java/com/filevault/common/exception/InvalidFileException.java`

### What is this file?
A specialized business exception thrown whenever an uploaded file fails validation checks (empty file, invalid filename, or MIME type mismatch between client declaration and magic-byte inspection). It maps to **`HttpStatus.BAD_REQUEST` (400)**.

### Line-by-Line Breakdown:

#### `package com.filevault.common.exception;`
- Belongs to the common exception package, consumed by `MimeTypeDetector`, `FileService`, and controller validation logic.

#### `public class InvalidFileException extends AppException`
- Extends `AppException`, inheriting unchecked `RuntimeException` mechanics and `HttpStatus.BAD_REQUEST`.

#### Class Fields:
- `private final String filename;` — The name of the offending file.
- `private final String declaredMimeType;` — What the client header claimed.
- `private final String actualMimeType;` — What Apache Tika binary inspection detected.
- `private final String reason;` — Specific violation reason (e.g. `"MIME type mismatch"`, `"Empty file"`).

#### Constructor 1: `InvalidFileException(String message)`
- Fallback for general file validation errors.

#### Constructor 2: `InvalidFileException(String filename, String declaredMimeType, String actualMimeType)`
- Specialized constructor for **MIME spoofing detection**.
- Generates a clear error message:
  `"File 'invoice.pdf' failed validation: declared MIME 'application/pdf' does not match detected binary MIME 'application/x-dosexec'."`

#### Constructor 3: `InvalidFileException(String filename, String reason)`
- Specialized constructor for **empty files or path traversal**:
  `"File 'report.docx' is invalid: File content is empty (0 bytes)."`

---

## 💡 Core Concept: Rate Limiting & The Token Bucket Algorithm

### 1. The Real-World Analogy: The Nightclub Bouncer & The Token Dispenser

Imagine a popular nightclub with a strict bouncer standing at the door:
- The bouncer holds a small bucket with **2 tokens** (burst capacity).
- Every 1 second, the club manager drops **2 new tokens** into the bucket (refill rate).
- To enter or make an order, each guest must hand the bouncer **1 token**.

```text
       ┌────────────────────────────────────────────────────────┐
       │             TOKEN BUCKET (Bucket4j Model)              │
       │   Capacity: 2 tokens | Refill: 2 tokens per 1 second   │
       └───────────────────────────┬────────────────────────────┘
                                   │
              Incoming Request 1   ▼   Consumes 1 token (1 token remaining)  --> ✅ Allowed
              Incoming Request 2   ▼   Consumes 1 token (0 tokens remaining) --> ✅ Allowed
              Incoming Request 3   ▼   BUCKET EMPTY! (0 tokens available)   --> ❌ REJECTED!
                                   │
                                   ▼
        ┌──────────────────────────────────────────────────────────────┐
        │  THROW RateLimitExceededException                            │
        │  HTTP Status: 429 Too Many Requests                          │
        │  HTTP Response Header: "Retry-After: 1"                      │
        │  Message: "Rate limit exceeded. Please wait 1 second(s)..."  │
        └──────────────────────────────────────────────────────────────┘
```

If a client sends 2 requests in a rapid burst, both succeed. But if they fire a 3rd request before the second is up, the bouncer immediately blocks them!

---

### 2. Why Rate Limiting is Critical in Production APIs

Without rate limiting, your backend is vulnerable to several catastrophic risks:

1. **Brute-Force Password Guessing**:
   An attacker can write a Python script hitting `/api/v1/auth/login` 5,000 times a second trying dictionary passwords.
2. **Resource Starvation (Disk & CPU)**:
   Calculating streaming SHA-256 hashes and writing files to disk is CPU- and I/O-intensive. If a rogue client uploads 50 files simultaneously, the server's CPU spikes to 100%, degrading performance for all other users.
3. **Denial of Service (DoS)**:
   A malicious user or buggy frontend loop can easily overwhelm your database connection pool (HikariCP's 10 connections).

---

### 3. The HTTP 429 Standard & The `Retry-After` Header

RFC 6585 defines the official HTTP status code for rate limiting: **`429 Too Many Requests`**.

A well-architected production API does not just say *"No"*; it provides **cooperative rate limiting** by telling the client exactly **when** it is allowed to try again using the `Retry-After` header:

```http
HTTP/1.1 429 Too Many Requests
Content-Type: application/json
Retry-After: 1

{
  "status": 429,
  "error": "Too Many Requests",
  "message": "Rate limit exceeded. Please wait 1 second(s) before retrying.",
  "path": "/api/v1/files"
}
```

This enables smart client libraries (like Axios or React Query) to read `Retry-After`, pause automatically, and retry seamlessly without failing the user experience.

---

## 📁 File 12: `filevault/src/main/java/com/filevault/common/exception/RateLimitExceededException.java`

### What is this file?
A custom exception thrown by our rate-limiting filter/interceptor whenever a client exceeds their allotted request allowance (2 requests/second per our project specification). It automatically maps to **`HttpStatus.TOO_MANY_REQUESTS` (429)**.

### Line-by-Line Breakdown:

#### `package com.filevault.common.exception;`
- Placed in `common.exception` so both HTTP filters (Step 23: `RateLimitFilter`) and rate limiting services (Step 22: `RateLimitService`) can throw it.

#### `public class RateLimitExceededException extends AppException`
- Extends our unified base class `AppException`.
- Unchecked exception (`RuntimeException`).

#### Class Fields:
- `private final long retryAfterSeconds;` — Stores the number of seconds the client must wait before retrying.
- Marked `final` for immutability.
- Lombok `@Getter` generates `getRetryAfterSeconds()` so `GlobalExceptionHandler` (Step 13) can extract this value and attach it as the HTTP `Retry-After` header!

#### Constructor 1: `RateLimitExceededException(String message)`
- Fallback constructor for generic rate limit messages (defaults `retryAfterSeconds` to 1).

#### Constructor 2: `RateLimitExceededException(long retryAfterSeconds)`
- Primary production constructor.
- Formats a clear, helpful message:
  `"Rate limit exceeded. Too many requests. Please wait %d second(s) before retrying."`

---

## 💡 Core Concept: Centralized Exception Handling & `@RestControllerAdvice`

### 1. The Real-World Analogy: The Emergency Room Triage

Imagine an emergency hospital where each individual doctor had to handle billing, security, insurance verification, translation, and pharmacy paperwork inside every single exam room:
- Every examination would require 50 lines of bureaucratic boilerplate.
- If insurance rules changed, you'd have to retrain all 100 doctors across every room.

In modern hospitals, doctors do one thing: **treat the patient**. If an emergency or paperwork issue arises, it is handed off to **Central Triage & Administration**.

In Spring Boot:
- **Controllers** and **Services** do one thing: **run business logic**. They never write `try-catch` blocks to format error responses.
- If something goes wrong, they simply `throw new ResourceNotFoundException(...)` or `throw new StorageQuotaExceededException(...)`.
- **`GlobalExceptionHandler`** is our central triage: it catches every exception thrown anywhere in the application, translates it into the standard RFC 7807 `ErrorResponse`, logs it, and returns the correct HTTP status code.

```text
  [ Client HTTP Request: GET /api/v1/files/bad-id ]
                         │
                         ▼
  ┌─────────────────────────────────────────────────────────────┐
  │ FileController (Zero try-catch blocks!)                    │
  │   fileService.getFile(badId)                                │
  └──────────────────────┬──────────────────────────────────────┘
                         │
                         ▼ throws ResourceNotFoundException
  ┌─────────────────────────────────────────────────────────────┐
  │ SPRING BOOT DISPATCHER SERVLET INTERCEPTION                 │
  └──────────────────────┬──────────────────────────────────────┘
                         │ Routes unhandled exception to:
                         ▼
  ┌─────────────────────────────────────────────────────────────┐
  │ GlobalExceptionHandler (@RestControllerAdvice)             │
  │                                                             │
  │   @ExceptionHandler(ResourceNotFoundException.class)        │
  │   1. Extracts status: 404 NOT_FOUND                         │
  │   2. Packages into ErrorResponse(status=404, error=...)     │
  │   3. Returns ResponseEntity.status(404).body(errorResponse) │
  └──────────────────────┬──────────────────────────────────────┘
                         │
                         ▼ JSON Response
  HTTP/1.1 404 Not Found
  { "status": 404, "error": "Not Found", "message": "File not found...", "path": "/api/v1/files/bad-id" }
```

---

### 2. What Annotations Make This Work?

| Annotation | What It Tells Spring |
| :--- | :--- |
| **`@RestControllerAdvice`** | Combines `@ControllerAdvice` and `@ResponseBody`. Tells Spring: *"Intercept any exception thrown by ANY `@RestController` in the entire application, and serialize my return value directly to JSON."* |
| **`@ExceptionHandler(TargetException.class)`** | Applied to individual methods inside the advice class. Tells Spring: *"When `TargetException` occurs, execute this specific method to craft the response."* |
| **`@Slf4j` (Lombok)** | Automatically creates a private static SLF4J `log` instance (`LoggerFactory.getLogger(GlobalExceptionHandler.class)`) for structured server-side error logging. |

---

### 3. The Five Error Categories Handled

Our `GlobalExceptionHandler` handles five distinct categories of errors:

1. **Custom Domain Exceptions (`AppException` and its subclasses)**:
   - Catches `ResourceNotFoundException` (404), `StorageQuotaExceededException` (400), `InvalidFileException` (400), and `RateLimitExceededException` (429).
   - If the exception is `RateLimitExceededException`, it dynamically adds the **`Retry-After: <seconds>`** HTTP header!
2. **Form / DTO Validation Failures (`MethodArgumentNotValidException`)**:
   - Thrown automatically when a request body fails Bean Validation (`@Valid`, `@NotBlank`, `@Email`, `@Size`).
   - Extracts all field errors from `BindingResult` and builds a field-by-field error map:
     `{"email": "Must be valid format", "password": "Must be at least 8 characters"}`.
3. **Multipart Upload Breaches (`MaxUploadSizeExceededException`)**:
   - Thrown when a file upload exceeds the limits configured in `application.yaml` (50MB single file, 200MB batch).
   - Maps to **HTTP 413 Payload Too Large**.
4. **Security & Authentication Errors (`BadCredentialsException`, `AccessDeniedException`)**:
   - Invalid username/password or unauthorized role access.
   - Maps to **HTTP 401 Unauthorized** and **HTTP 403 Forbidden**.
5. **Unexpected Server Errors (`Exception.class` - The Safety Net)**:
   - Catches unexpected NullPointerExceptions, database timeouts, or unknown bugs.
   - **Crucial Security Best Practice (OWASP)**: Logs the full stack trace internally for developer debugging, but **NEVER** leaks raw SQL or internal file paths to the client. Returns a safe, sanitized message: `"An unexpected internal error occurred."` with HTTP 500.

---

## 📁 File 13: `filevault/src/main/java/com/filevault/common/exception/GlobalExceptionHandler.java`

### What is this file?
The centralized error handling hub for the entire application. It intercepts every exception thrown across controllers, converts them into standard RFC 7807 `ErrorResponse` objects, injects headers (such as `Retry-After`), and guarantees consistent API contracts.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Slf4j`: Generates the logger for incident recording.
- `@RestControllerAdvice`: Activates Spring's global controller interceptor with automatic JSON serialization.

#### `handleAppException(AppException ex, HttpServletRequest request)`:
- Catches our base exception and all 4 child exceptions.
- Reads `ex.getStatus()` and `ex.getMessage()`.
- If `ex instanceof RateLimitExceededException`, retrieves `getRetryAfterSeconds()` and adds `HttpHeaders.RETRY_AFTER`.
- Returns `ResponseEntity<ErrorResponse>`.

#### `handleValidationException(MethodArgumentNotValidException ex, HttpServletRequest request)`:
- Iterates over `ex.getBindingResult().getFieldErrors()`.
- Collects them into a `Map<String, String>` using `Collectors.toMap()`.
- Calls `ErrorResponse.ofValidation(message, path, validationErrors)`.

#### `handleMaxSizeException(MaxUploadSizeExceededException ex, HttpServletRequest request)`:
- Maps file overflow to `HttpStatus.CONTENT_TOO_LARGE` (413) (the modern RFC 9110 standard replacing deprecated `PAYLOAD_TOO_LARGE`).

#### `handleSecurityExceptions(...)`:
- Maps `BadCredentialsException` to `HttpStatus.UNAUTHORIZED` (401).
- Maps `AccessDeniedException` to `HttpStatus.FORBIDDEN` (403).

#### `handleGlobalException(Exception ex, HttpServletRequest request)`:
- The catch-all safety net.
- `log.error("Unhandled server exception at [{}]: ", request.getRequestURI(), ex)` logs full stack trace.
- Returns a safe HTTP 500 error to the client.

---

## 💡 Core Concept: Content-Addressable Storage (CAS) & Streaming SHA-256 Hashing

### 1. The Human Fingerprint Analogy: How CAS Works

In traditional file systems, files are located by their **name and path** (e.g., `/photos/vacation.jpg`). If you copy that photo 10 times into 10 different folders, you waste 10x the disk space.

In **Content-Addressable Storage (CAS)** (the technology behind Git and Docker):
- A file is addressed and named **not by its user-given name, but by the cryptographic fingerprint of its contents**.
- No matter what the user names the file (`my_pic.jpg`, `cats.png`, `IMG_001.jpg`), if the underlying bytes are identical, their **SHA-256 hash** will be 100% identical:
  `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`

```text
User A uploads "resume_final.pdf" ──┐
                                     ├──> Both have exact same SHA-256 Hash!
User B uploads "my_document.pdf"  ──┘    "8f434346648f6b96df89dda901c5176b..."
                                                          │
                                                          ▼
                                            Only ONE physical copy saved!
                                            /storage/8f434346648f6b96df89dda...
```

---

### 2. What is SHA-256?

**SHA-256** stands for **Secure Hash Algorithm (256-bit)**:
- It takes input data of any size (from a 1-character text file to a 50-megabyte PDF).
- It produces a fixed **256-bit (32 bytes)** cryptographic digest.
- Represented in hexadecimal, it is always exactly **64 lowercase characters** (`0-9`, `a-f`).
- **Collision Resistance**: The probability of two different files producing the same SHA-256 hash is roughly $1 \text{ in } 2^{256}$ (about $10^{77}$). That is greater than the total number of atoms in the entire observable universe. You can trust with absolute mathematical certainty that two files with the same hash are identical.

---

### 3. The Memory Trap: `byte[]` vs. Streaming `InputStream`

Why can't we simply do `byte[] data = file.getBytes()` and hash that array?

```text
❌ In-Memory Approach (Naive):
User uploads 50 MB file ──> JVM allocates 50 MB on Heap RAM ──> Hashing runs
If 10 users upload simultaneously: 10 × 50 MB = 500 MB RAM consumed instantly!
💥 Consequence: Java Garbage Collector pauses, server slows down, OutOfMemoryError.

✅ Streaming Buffer Approach (Production):
User uploads 50 MB file ──> Read in tiny 8 KB buffer ──> Update MessageDigest ──> Repeat
Memory used: ONLY 8 KB of RAM regardless of whether the file is 10 KB or 50 MB!
🚀 Consequence: Constant O(1) memory usage, high throughput, zero memory spikes.
```

Our `HashUtils` utility processes input streams chunk-by-chunk using an 8,192-byte (8 KB) buffer:
```java
byte[] buffer = new byte[8192];
int bytesRead;
while ((bytesRead = inputStream.read(buffer)) != -1) {
    digest.update(buffer, 0, bytesRead);
}
```

---

### 4. Hexadecimal Encoding: Converting Bytes to 64 Hex Chars

The raw output of `MessageDigest.digest()` is a 32-byte array (`byte[]`). 
Each raw byte (-128 to 127) must be converted into two hexadecimal characters:
- Byte value `0` becomes `"00"`
- Byte value `255` becomes `"ff"`
- Total: 32 bytes $\times$ 2 characters = 64 hex characters.

We use a high-performance `StringBuilder` with `String.format("%02x", b)` (or bit-shifting) to produce the exact 64-character lowercase string needed for database storage and file naming on disk.

---

## 📁 File 14: `filevault/src/main/java/com/filevault/common/util/HashUtils.java`

### What is this file?
A stateless utility class that calculates streaming SHA-256 checksums from `InputStream` or byte arrays, and validates whether a given string is a valid SHA-256 hash.

### Line-by-Line Breakdown:

#### Class Structure & Private Constructor:
- `public final class HashUtils`: Marked `final` so it cannot be subclassed.
- `private HashUtils() { ... }`: Utility classes contain only static methods and must never be instantiated (`new HashUtils()` throws `UnsupportedOperationException`).

#### Constants:
- `ALGORITHM = "SHA-256"`: The cryptographic algorithm name.
- `BUFFER_SIZE = 8192` (8 KB): The streaming chunk buffer size.
- `SHA256_PATTERN`: Compiled regular expression `^[a-fA-F0-9]{64}$` for validating hash formats without recompiling the regex on every request.

#### `calculateSha256(InputStream inputStream)`:
- Takes an open `InputStream` (from a Spring `MultipartFile` or disk file).
- Reads the stream in 8 KB chunks and feeds each chunk into `digest.update(buffer, 0, bytesRead)`.
- Calls `digest.digest()` to finalize the 32-byte hash.
- Converts the bytes into a 64-character hex string.

#### `calculateSha256(byte[] data)`:
- Overloaded convenience method for in-memory byte arrays.

#### `isValidSha256(String hash)`:
- Fast validation helper returning `true` only if the string is non-null and matches the 64-character hex format.

---

## 💡 Core Concept: Apache Tika & Deep Magic-Byte Binary Inspection

### 1. The Chemistry Lab Analogy: Why We Test Binary Molecular Signatures

Imagine a chemical supply company receiving a drum labeled *"Drinking Water"*:
- A careless warehouse worker checks the label, believes it, and ships it to a grocery store.
- A quality assurance lab never trusts the printed sticker. They draw a 5-milliliter droplet and place it in a mass spectrometer. The test reveals the liquid is actually concentrated sulfuric acid.

In file security:
- The **client's filename** (`invoice.pdf`) and **HTTP header** (`Content-Type: application/pdf`) are just external stickers that an attacker can easily forge.
- **Apache Tika** is our server's mass spectrometer. It ignores external labels, reads the actual binary header bytes at the start of the file, and identifies the true format with cryptographic precision.

```text
[ Client Upload: invoice.pdf ]
         │
         ▼
┌─────────────────────────────────────────────────────────────┐
│ MimeTypeDetector (@Component Singleton)                    │
│                                                             │
│ 1. Mark stream at position 0 (mark limit: 8192 bytes)       │
│ 2. Read first few magic bytes                               │
│ 3. Match against Apache Tika internal MIME dictionary       │
│ 4. Rewind stream back to position 0 (reset!)                │
│ 5. Return detected MIME: e.g. "application/pdf"             │
└──────────────────────────────┬──────────────────────────────┘
                               │
                               ▼
┌─────────────────────────────────────────────────────────────┐
│ Consistency Verification:                                   │
│ Does declared "application/pdf" == detected "application/pdf"?│
│   ├── YES: Proceed to CAS deduplication & storage!          │
│   └── NO:  Throw InvalidFileException (HTTP 400 Bad Request) │
└─────────────────────────────────────────────────────────────┘
```

---

### 2. The Stream Rewinding Problem (`mark` and `reset`)

An `InputStream` in Java is a **unidirectional conveyor belt**. Once you read byte 0 through byte 100, the conveyor belt has moved forward.

If Apache Tika reads the first 100 bytes to check the magic signature, and then passes that same stream to `HashUtils` or disk storage:
- `HashUtils` would start hashing from byte 101!
- The SHA-256 hash would be completely wrong, and the saved file would be corrupted because the first 100 bytes are missing!

#### The Solution: `BufferedInputStream.mark(limit)` and `reset()`
```java
InputStream stream = inputStream.markSupported() ? inputStream : new BufferedInputStream(inputStream);
stream.mark(8192); // Place a bookmark at the start of the stream

String mimeType = tika.detect(stream, filename);

stream.reset(); // Rewind the conveyor belt back to the bookmark (byte 0)!
```
By bookmarking and rewinding, Tika inspects the file while leaving the stream 100% intact for downstream hashing and disk persistence.

---

### 3. Why a Spring `@Component` Singleton Instead of `new Tika()`?

Initializing Apache Tika (`new Tika()`) involves:
1. Parsing several large XML configuration files containing thousands of MIME patterns.
2. Building an internal in-memory decision tree.
3. This initialization takes **~150 to 300 milliseconds** of CPU time.

If you called `new Tika()` on every uploaded file:
- File uploads would suffer a 300ms latency penalty.
- Memory allocation would spike under high traffic.

By annotating `MimeTypeDetector` with **`@Component`**, Spring Boot instantiates the Tika engine **only once** when the application boots up. The warm singleton instance is kept in memory and reused across all requests, allowing subsequent file detections to complete in **less than 1 millisecond**!

---

### 4. MIME Normalization & Compatibility Handling

Real-world HTTP headers frequently contain extra parameters or common synonyms:
- `text/plain; charset=utf-8` vs. `text/plain`
- `image/jpeg` vs. `image/jpg`
- `application/x-zip-compressed` vs. `application/zip`

Our detector includes normalization logic to strip parameter suffixes (like `; charset=...`) and handle standard equivalencies so legitimate uploads are not falsely rejected.

---

## 📁 File 15: `filevault/src/main/java/com/filevault/common/util/MimeTypeDetector.java`

### What is this file?
A Spring-managed `@Component` service that uses Apache Tika to inspect the binary magic bytes of uploaded files, determine their true MIME type, and verify consistency against the client's declared MIME type to prevent file masquerading attacks.

### Line-by-Line Breakdown:

#### Class Annotations & Architecture:
- `@Slf4j`: For logging detected MIME types and inspection warnings.
- `@Component`: Registers this class as a Spring-managed singleton bean so the heavyweight Tika engine is initialized once at startup.

#### Fields:
- `private final Tika tika`: The underlying Apache Tika detection engine instance.
- `MARK_LIMIT = 8192`: 8 KB buffer limit used for stream bookmarking.

#### `detectMimeType(InputStream inputStream, String filename)`:
- Ensures the stream supports bookmarking (`BufferedInputStream`).
- Marks the stream at position 0 (`stream.mark(MARK_LIMIT)`).
- Calls `tika.detect(stream, filename)` to read magic bytes.
- Rewinds the stream with `stream.reset()`.
- Returns the detected canonical MIME type (e.g. `"application/pdf"`, `"image/png"`).

#### `detectMimeType(byte[] data, String filename)`:
- Overloaded helper for in-memory byte arrays.

#### `isMimeTypeConsistent(String declaredMime, String actualMime)`:
- Strips parameter suffixes (e.g., `; charset=utf-8`).
- Compares normalized strings case-insensitively.
- Handles known synonyms (e.g. `image/jpeg` $\leftrightarrow$ `image/jpg`).
- Returns `true` if types match; `false` if spoofing is suspected.

---

## 💡 Core Concept: Interactive API Documentation via OpenAPI 3 & Swagger UI

### 1. The Restaurant Menu & Tasting Room Analogy

Imagine walking into a restaurant with blank walls, no menu, and a closed kitchen window:
- To order food, you have to guess what ingredients the chef has. If you guess wrong, the kitchen shouts an error at you.
- That is what an undocumented backend feels like to a frontend engineer, mobile developer, or QA tester.

**OpenAPI 3 (Swagger UI)** is the ultimate interactive menu:
- It automatically lists **every endpoint** in your system (`POST /api/v1/auth/login`, `POST /api/v1/files`, `GET /api/v1/shares`).
- It shows the exact JSON request body required, field validation constraints (`@NotBlank`, `@Size`), and every possible response code (200, 400, 401, 404, 429).
- Best of all, it provides a live **"Try It Out"** button where anyone with a browser can execute real API calls and file uploads directly against your running server without needing Postman or cURL!

```text
┌─────────────────────────────────────────────────────────────┐
│                    SWAGGER UI DASHBOARD                     │
│               http://localhost:8080/swagger-ui.html         │
├─────────────────────────────────────────────────────────────┤
│ 🔒 Authorize [Bearer JWT]                                   │
├─────────────────────────────────────────────────────────────┤
│ ▶ /api/v1/auth/register    [POST] Register new user         │
│ ▶ /api/v1/auth/login       [POST] Authenticate & obtain JWT │
│ ▶ /api/v1/files/upload     [POST] Multipart file upload     │
│ ▶ /api/v1/files/{id}       [GET]  Download file bytes       │
│ ▶ /api/v1/shares           [POST] Grant file permissions    │
└─────────────────────────────────────────────────────────────┘
```

---

### 2. The 🔒 Authorize Button: JWT Bearer Token Integration

Most endpoints in our File Vault are secured with **JSON Web Tokens (JWT)**:
- Requests require the HTTP header: `Authorization: Bearer <token>`.
- By default, Swagger UI does not know how to send this header.
- In `OpenApiConfig.java`, we define a **`SecurityScheme`**:
  ```java
  new SecurityScheme()
      .type(SecurityScheme.Type.HTTP)
      .scheme("bearer")
      .bearerFormat("JWT")
  ```
- This triggers Swagger UI to render an **"Authorize" button** (with a padlock icon 🔒) at the top of the documentation page.
- Developers log in once, copy their JWT token, paste it into Swagger's modal dialog, and Swagger will automatically attach `Authorization: Bearer <token>` to all subsequent interactive API tests!

---

## 📁 File 16: `filevault/src/main/java/com/filevault/config/OpenApiConfig.java`

### What is this file?
A Spring `@Configuration` class that customizes the OpenAPI 3 metadata (title, version, description, contact) and configures the global JWT Bearer security scheme for Swagger UI.

### Line-by-Line Breakdown:

#### Class Annotation:
- `@Configuration`: Marks this class as a Spring configuration bean factory. Spring executes `@Bean` methods inside this class during startup.

#### Method: `@Bean public OpenAPI customOpenAPI()`:
- Returns an `io.swagger.v3.oas.models.OpenAPI` bean that SpringDoc uses to generate the API specification.

#### `new Info()`:
- `.title("Secure File Vault API")`: The main header shown at the top of Swagger UI.
- `.version("1.0.0")`: API version indicator.
- `.description(...)`: Formatted overview explaining Content-Addressable Storage, deduplication, and rate limiting.
- `.contact(...)`: Developer name and repository links.

#### `new SecurityRequirement().addList(SECURITY_SCHEME_NAME)`:
- Declares that API endpoints are protected by the JWT Bearer security scheme by default.

#### `.components(new Components().addSecuritySchemes(...))`:
- Registers the Bearer token scheme definition (`type = HTTP`, `scheme = "bearer"`, `bearerFormat = "JWT"`), which activates the Swagger 🔒 Authorize dialog.

---

## 💡 Core Concept: Type-Safe Configuration Binding via `@ConfigurationProperties`

### 1. The Real-World Problem: Loose Keys vs. Structured Objects

In your very first question, you noticed an IDE warning on line 79 of `application.yaml`:
```text
Unknown property 'filevault' @[.../application.yaml:L79]
```
Why did the IDE say that? Because `application.yaml` contained custom properties (`filevault.storage.upload-dir`, `filevault.jwt.secret`) that were not yet bound to any Java object!

#### The Naive Way (`@Value`) vs. The Production Way (`@ConfigurationProperties`)

In beginner tutorials, people inject settings by scattering `@Value` annotations in every service:
```java
// ❌ NAIVE & FRAGILE (@Value):
@Value("${filevault.storage.upload-dir}")
private String uploadDir;

@Value("${filevault.quota.default-user-quota-bytes}")
private long quota;
```

**Why `@Value` is dangerous in production**:
1. **Typo Nightmare**: If you accidentally type `${filevalut.storage.upload-dir}` (spelling error), the compiler does not stop you. The application crashes only at runtime when that specific class is instantiated!
2. **Scattered Configuration**: If 5 services need the storage upload directory, you repeat `@Value` 5 times.
3. **No Central Source of Truth**: There is no single Java class you can open to see all custom settings.

---

### 2. The Production Solution: Type-Safe Binding

Spring Boot provides **`@ConfigurationProperties(prefix = "filevault")`**. 

Instead of scattered `@Value` tags, we create a single structured Java object that mirrors the YAML hierarchy:

```text
application.yaml                       Java Class: StorageProperties
───────────────────────────────       ─────────────────────────────────────────
filevault:                            @ConfigurationProperties(prefix = "filevault")
  storage:                     ───>   private Storage storage = new Storage();
    upload-dir: ./storage               └── String uploadDir = "./storage"
  quota:                       ───>   private Quota quota = new Quota();
    default-user-quota-bytes: 10485760   └── long defaultUserQuotaBytes = 10485760
  rate-limit:                  ───>   private RateLimit rateLimit = new RateLimit();
    capacity: 2                         ├── int capacity = 2
    refill-tokens: 2                    ├── int refillTokens = 2
    refill-duration-seconds: 1          └── int refillDurationSeconds = 1
  jwt:                         ───>   private Jwt jwt = new Jwt();
    secret: "9a8b..."                   ├── String secret = "9a8b..."
    expiration-ms: 86400000             └── long expirationMs = 86400000
```

#### Why This is Superior:
- **Full Type Safety**: Numbers (`long`, `int`) are automatically parsed into numeric Java types.
- **IDE Autocomplete**: The IDE can inspect the Java class and provide autocomplete inside `application.yaml`!
- **Single Injectable Bean**: Any service that needs configuration simply injects `StorageProperties`:
  ```java
  @Service
  @RequiredArgsConstructor
  public class FileService {
      private final StorageProperties storageProperties;
      
      public void save() {
          String path = storageProperties.getStorage().getUploadDir();
      }
  }
  ```

---

## 📁 File 17: `filevault/src/main/java/com/filevault/config/StorageProperties.java`

### What is this file?
The central type-safe configuration holder for all custom File Vault domain properties defined under the `filevault.*` prefix in `application.yaml`.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Configuration`: Marks this class as a Spring-managed configuration bean so it is automatically instantiated and available for injection anywhere in the project.
- `@ConfigurationProperties(prefix = "filevault")`: Tells Spring Boot to bind all properties starting with `filevault` into the fields of this class.
- `@Getter` / `@Setter` (Lombok): Required because Spring's configuration binder uses standard getters and setters to reflectively populate values from YAML.

#### Nested Static Classes:
We divide the configuration into 4 logical groups mirroring the YAML structure:

1. **`Storage`**:
   - `uploadDir`: Filesystem directory path where physical CAS blob files are stored (`./storage`).
2. **`Quota`**:
   - `defaultUserQuotaBytes`: Default storage quota for newly registered users (10 MB = 10,485,760 bytes).
3. **`RateLimit`**:
   - `capacity`: Maximum token bucket burst limit (2 requests).
   - `refillTokens`: Number of tokens added during each refill cycle (2 tokens).
   - `refillDurationSeconds`: Refill window in seconds (1 second).
4. **`Jwt`**:
   - `secret`: 256-bit cryptographic HMAC signing key for JWT tokens.
   - `expirationMs`: Token validity lifetime in milliseconds (86,400,000 ms = 24 hours).

---

## 💡 Core Concept: Stateless Authentication with JSON Web Tokens (JWT)

### 1. The Real-World Analogy: Hotel Room Keycard vs. Digital Passport

#### The Stateful Approach (Traditional Sessions):
- You log into a website $\rightarrow$ server creates a session record in server RAM (`sessionId = "xyz123"`), and gives you a cookie.
- On every single click, your browser sends the cookie $\rightarrow$ server searches its RAM to find `"xyz123"`.
- **The Problem in Distributed Systems**: If you scale your backend to 3 servers behind a load balancer, Server 2 doesn't have the session stored by Server 1! You are suddenly logged out.

#### The Stateless Approach (JWT - The Digital Passport):
- When you pass through airport customs, you hand the border guard your passport.
- Your passport contains your name, nationality, and expiry date (**The Claims**), and is stamped with an official holographic government seal (**The Cryptographic Signature**).
- The border guard does **not** need to call your home country's database! They inspect the seal. If the seal is authentic and the expiry date hasn't passed, you enter.
- **In our Backend**: When a user logs in, we give them a signed **JWT token**. On every request, the user sends this token in the header:
  `Authorization: Bearer eyJhbGciOi...`
  Our server only needs to verify the cryptographic signature. It does not touch the database or server RAM!

```text
┌────────────────────────────────────────────────────────────────────────┐
│                        ANATOMY OF A JWT TOKEN                          │
│     eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhbGljZSJ9.dBjftJeZ4CVP-mB92K...     │
├───────────────────┬───────────────────────────┬────────────────────────┤
│   1. HEADER       │   2. PAYLOAD (Claims)     │   3. SIGNATURE         │
│   (Algorithm)     │   (User data & Expiry)    │   (Cryptographic Seal) │
│                   │                           │                        │
│   {               │   {                       │   HMACSHA256(          │
│     "alg": "HS256"│     "sub": "alice",       │     header + payload,  │
│   }               │     "role": "ROLE_USER",  │     SECRET_KEY         │
│                   │     "exp": 1731600000     │   )                    │
│                   │   }                       │                        │
└───────────────────┴───────────────────────────┴────────────────────────┘
```

---

### 2. Why Can't an Attacker Forge or Edit the Token?

A user can decode the payload (it is just Base64-encoded JSON). An attacker might try to open their token and change `"role": "ROLE_USER"` to `"role": "ROLE_ADMIN"`.

**What happens when they send that tampered token to our server?**
- Our server calculates: `HMACSHA256(tampered_header + tampered_payload, our_secret_key)`.
- The newly calculated hash will **not match** the signature attached to the token!
- Because only our backend knows the secret key (`9a8b7c6d...`), an attacker cannot generate a valid signature for their modified payload.
- The token is immediately rejected with `SignatureException`!

---

### 3. Modern JJWT 0.12 API

Our project uses the latest **JJWT 0.12.6** library. JJWT 0.12 modernized the API:
- `Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))`: Safely creates a cryptographic `SecretKey`.
- `Jwts.builder()`: Fluent builder for token construction.
- `Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token)`: Type-safe, thread-safe signed token parser.

---

## 📁 File 18: `filevault/src/main/java/com/filevault/security/JwtTokenProvider.java`

### What is this file?
The central cryptographic utility component that generates, signs, parses, and validates JSON Web Tokens (JWT) using HMAC-SHA256.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Slf4j`: For logging token validation errors (e.g. expired tokens, malformed tokens) without leaking secrets.
- `@Component`: Registers this provider as a Spring-managed singleton bean so it can be injected into authentication filters and controllers.

#### Constructor Injection:
- Injects `StorageProperties storageProperties` (Step 17).
- Reads `storageProperties.getJwt().getSecret()` and `storageProperties.getJwt().getExpirationMs()`.
- Converts the secret string into a cryptographic `SecretKey` using `Keys.hmacShaKeyFor(...)`.

#### `generateToken(Authentication authentication)` & `generateToken(String username, String role)`:
- Sets the `subject` to the user's username.
- Adds custom claims (e.g. user `role`).
- Sets `issuedAt` to the current timestamp.
- Sets `expiration` to `now + expirationMs` (24 hours).
- Cryptographically signs the payload with `signWith(secretKey)` and serializes to the compact dot-separated string.

#### `getUsernameFromToken(String token)`:
- Parses the signed claims and returns `claims.getSubject()`.

#### `validateToken(String token)`:
- Verifies the signature and expiration against our secret key.
- Gracefully catches all specific JJWT exceptions:
  - `SecurityException` / `SignatureException`: Invalid signature (token was tampered with!).
  - `MalformedJwtException`: Invalid token format.
  - `ExpiredJwtException`: Token has expired.
  - `UnsupportedJwtException`: Token format not supported.
  - `IllegalArgumentException`: Empty or null token.
- Returns `true` if valid; `false` otherwise.

---

## 🚦 Where We Are & What Comes Next

- **Completed**:
  - [x] Phase 1: Steps 1–4 (Build, Docker PostgreSQL, application.yaml, Flyway Schema)
  - [x] Phase 2: Steps 5–15 (Common Foundation, DTOs, Custom Exceptions, ExceptionHandler, HashUtils, MimeTypeDetector)
  - [x] Step 16: `OpenApiConfig.java` (Swagger / OpenAPI 3 interactive documentation)
  - [x] Step 17: `StorageProperties.java` (Type-safe configuration for storage & quotas)
- **Currently Implementing (Phase 3: Security & Rate Limiting)**:
  - [ ] Step 18: `JwtTokenProvider.java` (JWT generation, validation & claims parsing)
- **Next Steps**:
  - Step 19: `JwtAuthenticationFilter.java` (Bearer token extraction HTTP filter)
  - Step 20: `CustomUserDetailsService.java` (Spring Security UserDetails adapter)
  - Step 21: `SecurityConfig.java` (SecurityFilterChain, CORS & password encoder)
  - Steps 22–23: Rate Limiting (`RateLimitService`, `RateLimitFilter`)







