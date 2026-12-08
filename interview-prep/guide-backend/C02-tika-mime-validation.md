# C02: Apache Tika Magic-Byte Validation & Stream Rewinding

> **Course Type**: Core
> **Navigation**: [Back to Study Guide](../filevault/guide.md) | Prerequisites: [C01](./C01-cas-deduplication.md) | Next: [C03 Bucket4j Rate Limiting](./C03-bucket4j-rate-limiting.md)
> **Maps To**: B2 | [Q3 in Interview Q&A](../filevault/interview-qa.md#q3-how-does-apache-tika-inspect-streams-without-breaking-sha-256-hashing)

---

## Lesson Focus
Learn how Secure File Vault inspects **binary magic bytes** via Apache Tika without loading entire files into RAM or consuming the `InputStream` needed for SHA-256 hashing and storage.

---

## Call Chain & Responsibilities

```text
FileService.uploadFile()
  ├── 1. Capture declaredMime = file.getContentType()
  ├── 2. Open BufferedInputStream(file.getInputStream())
  ├── 3. MimeTypeDetector.detectMimeType(mimeStream, filename)
  │      ├── stream.mark(8192)
  │      ├── tika.detect(stream, filename)   <-- reads only leading header bytes
  │      └── finally { stream.reset(); }     <-- rewinds stream back to byte 0
  ├── 4. HashUtils.calculateSha256(file.getInputStream())
  └── 5. Store declaredMimeType + actualMimeType on UserFile
```

---

## Source Code Walkthrough

1. **Singleton Tika Initialization** — `filevault/src/main/java/com/filevault/common/util/MimeTypeDetector.java` (`L30–L50`):
   - `MimeTypeDetector` is a Spring `@Component` singleton initializing `this.tika = new Tika()` once at startup (`L48`). Parsing Tika's MIME signature XML on every upload would add unnecessary latency.
2. **Non-Destructive Stream Inspection (`mark`/`reset`)** — `MimeTypeDetector.java` (`detectMimeType`, `L72–L89`):
   - `MARK_LIMIT_BYTES = 8192` (`L38`).
   - Wraps non-markable streams in `BufferedInputStream` (`L78`), marks position 0 (`L79`), calls `tika.detect(stream, filename)` (`L82`), and calls `stream.reset()` inside `finally` (`L87`).
3. **Normalization & Alias Checking** — `MimeTypeDetector.java` (`isMimeTypeConsistent`, `L121–L171`):
   - `normalizeMimeType` strips `; charset=utf-8` parameters and lowercases.
   - `isCompatibleAlias` handles known equivalents like `image/jpeg` $\leftrightarrow$ `image/jpg` and `application/zip` $\leftrightarrow$ `application/x-zip-compressed`.
4. **Upload Integration** — `FileService.java` (`L143–L153`, `L198–L199`):
   - Stores both `declaredMimeType` and `actualMimeType` on `UserFile`.

---

## Mechanisms, Trade-Offs & Boundaries

- **Why not `file.getBytes()`?**: Loading a 50 MB upload into a `byte[]` under 100 concurrent requests would allocate ~5 GB of heap and risk `OutOfMemoryError`. `BufferedInputStream` + `mark(8192)` caps inspection buffering at ~8 KB.
- **Current boundary**: `FileService.uploadFile` currently **records** both `declaredMimeType` and `actualMimeType` without rejecting mismatches via `isMimeTypeConsistent` yet. Enabling strict mismatch rejection (or blocking `text/html` / `image/svg+xml` on inline preview) is a policy toggle on top of this detector.

---

## What You Must Understand
- Why filename extensions and HTTP `Content-Type` headers are untrusted user input.
- How `InputStream.mark(8192)` and `reset()` let you inspect headers without buffering a whole file in memory.

## What You Must Remember
- `MARK_LIMIT_BYTES = 8192` (8 KB) in `MimeTypeDetector`.
- `MimeTypeDetector` is a Spring `@Component` singleton so `new Tika()` only runs once at startup.
- **Interview Q&A**: Review [Q3](../filevault/interview-qa.md#q3-how-does-apache-tika-inspect-streams-without-breaking-sha-256-hashing).
