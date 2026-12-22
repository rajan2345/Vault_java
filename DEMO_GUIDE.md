# 🎬 Secure File Vault — Live & Remote Demo Guide

> 📌 **Purpose**: This is your step-by-step playbook to demo **Secure File Vault** to recruiters, interviewers, or teammates—both **with your laptop** and **without your laptop (from GitHub alone)**.  
> Whenever we add a new feature from [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md), we append its demo script here!

---

## Part 1: How to Show a Live Demo Without Your Laptop (Only GitHub!)

If someone asks for a demo while you only have access to **GitHub** (on a phone, tablet, or an interviewer's computer), you have **3 reliable ways** depending on how much time you have:

### Option 1: GitHub Codespaces (Best — Real Live Running API in Any Browser!)
GitHub gives every repository a free cloud Linux VM + VS Code right inside the browser (including Docker support!).
1. Open your GitHub repository in any browser.
2. Click the green **`<> Code`** button $\rightarrow$ **`Codespaces`** tab $\rightarrow$ **`Create codespace on main`**.
3. Wait ~1–2 minutes for the cloud terminal to load, then run:
   ```bash
   docker compose up -d
   cd filevault
   ./mvnw spring-boot:run
   ```
4. Codespaces automatically detects port `8080` and gives you a public/private **HTTPS URL** (e.g. `https://<codespace>-8080.app.github.dev`).
5. Open **`<that-url>/swagger-ui/index.html`** in a browser tab and demo every endpoint live!
*(Tip: When finished, stop/delete the Codespace so you don't burn free monthly hours.)*

### Option 2: 2-Minute Pre-Recorded Video + Architecture Diagram (Zero Failure Risk!)
Interviewers love a fast backup if Wi-Fi/Docker is slow:
1. Record a crisp **2–3 minute screen recording** once on your laptop showing:
   - `docker compose up -d` + `./mvnw spring-boot:run`
   - Register/Login in Swagger UI
   - Uploading a file + proving deduplication (`reference_count = 2`) in `psql`
   - Sharing (`READ`) + `403` on unauthorized delete
   - Rate limit (`429`) + `audit_logs` table
2. Upload it as an **Unlisted YouTube video** or **Loom link** and put the link at the very top of your GitHub `README.md`.
3. Even from a phone, you can tap the link and narrate your system live!

### Option 3: 3-Minute GitHub Code Walkthrough (If No Terminal/Video Is Possible)
Open these 5 files on GitHub in order to prove production depth without running anything:
1. **Schema & CAS Dedup**: `V1__initial_schema.sql` (`users`, `file_contents` with `sha256_hash` + `reference_count`, `user_files`, `file_shares`, `audit_logs`).
2. **Upload, Magic-Byte Defense & Quota**: `FileService.java` + `MimeTypeDetector.java` (Apache Tika) + `LocalStorageServiceImpl.java`.
3. **Stateless Security**: `SecurityConfig.java` + `JwtAuthenticationFilter.java`.
4. **Rate Limiting**: `RateLimitFilter.java` (Bucket4j token bucket).
5. **Async Audit Trail**: `AuditService.java` (`@Async` non-blocking audit logging).

---

## Part 2: Step-by-Step Feature Demo Script (Current Build: Phases 1–7)

### Step 0: Start PostgreSQL & Spring Boot
Run in two terminal tabs (from the project root and `filevault/`):
```bash
# Terminal 1: Start PostgreSQL 16 via Docker Compose
docker compose up -d

# Terminal 2: Start Spring Boot API (runs Flyway migrations automatically)
cd filevault
./mvnw spring-boot:run
```
Open Swagger UI in your browser:
- `http://localhost:8080/swagger-ui/index.html`

> **How to Run ANY Demo Below in Swagger UI (Instead of `curl`)**:
> 1. Expand **`POST /api/v1/auth/login`** $\rightarrow$ **Try it out** $\rightarrow$ `{"username":"alice","password":"Password123!"}` $\rightarrow$ **Execute** $\rightarrow$ copy `data.accessToken`.
> 2. Click the green **`Authorize`** lock button at top-right $\rightarrow$ paste the raw JWT (**without** `"Bearer "`) $\rightarrow$ **Authorize** $\rightarrow$ **Close**.
> 3. Expand any endpoint below, click **Try it out**, paste parameters/JSON, and click **Execute**! *(To switch to Bob or Admin, re-run `/login`, click **Authorize** $\rightarrow$ **Logout**, and paste the new token.)*

> **What to say**: *"Spring Boot starts on port 8080, Flyway applies all versioned SQL migrations cleanly on PostgreSQL 16, and OpenAPI 3 docs are auto-generated."*

---

### Demo 1: Authentication, BCrypt Hashing & Stateless JWT
**Goal**: Show two isolated users (`alice` and `bob`) authenticating with signed JWTs.

```bash
# 1. Register Alice
curl -s -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","email":"alice@example.com","password":"Password123!"}' | jq

# 2. Register Bob
curl -s -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"bob","email":"bob@example.com","password":"Password123!"}' | jq

# 3. Login as Alice & save token
ALICE_TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","password":"Password123!"}' | jq -r '.data.accessToken')

# 4. Login as Bob & save token
BOB_TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"bob","password":"Password123!"}' | jq -r '.data.accessToken')

# 5. Verify authenticated profile endpoint
curl -s http://localhost:8080/api/v1/auth/me \
  -H "Authorization: Bearer $ALICE_TOKEN" | jq
```
> **What to say**: *"Passwords are salted and hashed with BCrypt. Login issues a stateless HMAC-signed JWT validated per request in `JwtAuthenticationFilter`—no server-side session state."*

---

### Demo 2: File Upload & Magic-Byte Spoofing Defense (Apache Tika)
**Goal**: Show real content inspection—renaming a fake file to `.jpg` gets rejected!

```bash
# 1. Create a real text file & upload as Alice (201 Created)
echo "Confidential Q4 financial summary" > /tmp/demo_report.txt
ALICE_FILE_ID=$(curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -F "file=@/tmp/demo_report.txt" | jq -r '.data.id')
echo "Uploaded File ID: $ALICE_FILE_ID"

# 2. Try uploading an executable/script disguised as a .jpg (Rejected!)
echo '#!/bin/sh\necho hacked' > /tmp/fake_image.jpg
curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -F "file=@/tmp/fake_image.jpg" | jq
```
> **What to say**: *"We never trust file extensions or client `Content-Type` headers. Apache Tika inspects the raw magic bytes of the stream so disguised scripts are rejected before hitting disk."*

---

### Demo 3: SHA-256 Content-Addressable Storage (CAS) Deduplication
**Goal**: Prove two users uploading the exact same file store **only 1 physical copy** on disk!

```bash
# Bob uploads the exact same file Alice already uploaded
BOB_FILE_ID=$(curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $BOB_TOKEN" \
  -F "file=@/tmp/demo_report.txt" | jq -r '.data.id')

# Check PostgreSQL to prove deduplication!
docker exec -it $(docker ps -qf "ancestor=postgres:16-alpine") psql -U vault_user -d filevault_db \
  -c "SELECT uf.id, u.username, uf.filename, fc.reference_count, LEFT(fc.sha256_hash, 12) AS sha256 FROM user_files uf JOIN users u ON uf.user_id = u.id JOIN file_contents fc ON uf.content_id = fc.id;"
```
*(In `fish` shell, replace `$(docker ...)` with `(docker ...)`.)*
> **What to say**: *"Notice `user_files` has 2 logical rows—one for Alice, one for Bob—but `file_contents` has only 1 physical blob with `reference_count = 2`! Disk usage is halved while each user keeps independent filenames, folders, and quotas."*

---

### Demo 4: Folders, Search & Pagination
**Goal**: Show hierarchical folder creation and dynamic JPA `Specification` filtering.

```bash
# Create a folder for Alice
curl -s -X POST http://localhost:8080/api/v1/files/folders \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name":"WorkDocs"}' | jq

# Search Alice's files with pagination & filename filter
curl -s "http://localhost:8080/api/v1/files?filename=demo&page=0&size=10" \
  -H "Authorization: Bearer $ALICE_TOKEN" | jq
```

---

### Demo 5: Granular File Sharing & Permission Enforcement
**Goal**: Alice shares her file with Bob (`READ`), Bob downloads it, Bob tries to delete it (`403 Forbidden`), Alice revokes access.

```bash
# 1. Alice shares her file with Bob with READ permission
curl -s -X POST "http://localhost:8080/api/v1/shares/$ALICE_FILE_ID" \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"targetUsername":"bob","permission":"READ"}' | jq

# 2. Bob downloads Alice's shared file (200 OK)
curl -s -I "http://localhost:8080/api/v1/files/$ALICE_FILE_ID/download" \
  -H "Authorization: Bearer $BOB_TOKEN"

# 3. Bob tries to DELETE Alice's file (403 Forbidden!)
curl -s -X DELETE "http://localhost:8080/api/v1/files/$ALICE_FILE_ID" \
  -H "Authorization: Bearer $BOB_TOKEN" | jq
```

---

### Demo 6: Safe CAS Reference-Counted Deletion
**Goal**: Deleting Alice's file decrements `reference_count` from `2` $\rightarrow$ `1` without breaking Bob's copy!

```bash
# Alice deletes her file
curl -s -X DELETE "http://localhost:8080/api/v1/files/$ALICE_FILE_ID" \
  -H "Authorization: Bearer $ALICE_TOKEN" | jq

# Bob can still download his own copy!
curl -s "http://localhost:8080/api/v1/files/$BOB_FILE_ID/download" \
  -H "Authorization: Bearer $BOB_TOKEN"
```
> **What to say**: *"Physical bytes in `./storage` are only unlinked when `reference_count` reaches `0`, preventing dangling pointers for other users."*

---

### Demo 7: Bucket4j Token-Bucket Rate Limiting (`429 Too Many Requests`)
**Goal**: Show API abuse protection before requests even hit Spring MVC controllers.

*(Temporarily set `filevault.rate-limit.capacity: 2` and `refill-tokens: 2` in `application.yaml` for this demo, then run:)*
```bash
for i in {1..5}; do
  echo -n "Request $i: "
  curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/api/v1/auth/me \
    -H "Authorization: Bearer $ALICE_TOKEN"
done
```
> **Expected Output**: First 2 requests return `200`, remaining burst requests return `429`.

---

### Demo 8: Non-Blocking `@Async` Audit Trail
**Goal**: Prove every security-sensitive action (`LOGIN`, `FILE_UPLOAD`, `FILE_SHARE`, `FILE_DELETE`) is recorded asynchronously without slowing down API latency.

```bash
docker exec -it $(docker ps -qf "ancestor=postgres:16-alpine") psql -U vault_user -d filevault_db \
  -c "SELECT event_type, actor_username, target_resource, created_at FROM audit_logs ORDER BY created_at DESC LIMIT 10;"
```

---

## Part 3: Upcoming Features Demo Log (Grows With `IDEA.md`)

### Demo 9: View-Only Multi-Media Content Previewer (`IDEA #1`)
**Goal**: Prove **both the Owner (`alice`) and a `READ`-only shared user (`bob`)** can preview **JPG, Video (MP4), Audio (MP3), PDF, and TXT** inline via `viewer.html` & `curl`—while **`.svg` / `.html` XSS previews return `403`**, **`Range` requests return `206 Partial Content`**, and **`download_count` stays `0`**!

> 💡 *Commands below use **`fish` shell**. In `bash`, replace `set VAR (cmd)` with `VAR=$(cmd)`.*

#### Step 1: Start Infrastructure & Spring Boot
```fish
# Terminal 1 (repo root): start PostgreSQL 16
docker compose up -d

# Terminal 2 (filevault/): start Spring Boot API
cd filevault
./mvnw spring-boot:run
```

#### Step 2: (Optional) Raise Alice's Quota for Larger Video/Audio Files
*(Default quota is 10 MB; bump Alice to 100 MB so JPG + PDF + MP3 + MP4 all fit comfortably.)*
```fish
docker exec -it (docker ps -qf "ancestor=postgres:16-alpine") psql -U vault_user -d filevault_db \
  -c "UPDATE users SET storage_quota_bytes = 104857600 WHERE username = 'alice';"
```

#### Step 3: Login Alice & Bob (Fresh Tokens)
```fish
# Register first only if your DB was reset; otherwise login directly
set ALICE_TOKEN (curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","password":"Password123!"}' | jq -r '.data.accessToken')

set BOB_TOKEN (curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"bob","password":"Password123!"}' | jq -r '.data.accessToken')
```

#### Step 4: Upload All Media Formats as Alice (Replace Paths With Your Real Files!)
```fish
set JPG_ID (curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $ALICE_TOKEN" -F "file=@/path/to/sample.jpg" | jq -r '.data.file.id')

set MP4_ID (curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $ALICE_TOKEN" -F "file=@/path/to/sample.mp4" | jq -r '.data.file.id')

set MP3_ID (curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $ALICE_TOKEN" -F "file=@/path/to/sample.mp3" | jq -r '.data.file.id')

set PDF_ID (curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $ALICE_TOKEN" -F "file=@/path/to/sample.pdf" | jq -r '.data.file.id')

# Upload an SVG to test Stored-XSS preview blocking
echo '<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>' > /tmp/xss_test.svg
set SVG_ID (curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $ALICE_TOKEN" -F "file=@/tmp/xss_test.svg" | jq -r '.data.file.id')

# Print all captured IDs
echo "JPG=$JPG_ID | MP4=$MP4_ID | MP3=$MP3_ID | PDF=$PDF_ID | SVG=$SVG_ID"
```

#### Step 5: Verify Owner Can Preview (Before Sharing With Anyone!)
```fish
# Owner JPG preview -> expect HTTP 200, Content-Disposition: inline, nosniff, no-store
curl -s -I "http://localhost:8080/api/v1/shares/$JPG_ID/preview" \
  -H "Authorization: Bearer $ALICE_TOKEN"

# Owner MP4 byte-range preview -> expect HTTP 206 Partial Content + Content-Range
curl -s -I "http://localhost:8080/api/v1/shares/$MP4_ID/preview" \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H "Range: bytes=0-1023"

# Owner SVG preview -> expect HTTP 403 Forbidden (XSS blocked!)
curl -s "http://localhost:8080/api/v1/shares/$SVG_ID/preview" \
  -H "Authorization: Bearer $ALICE_TOKEN" | jq
```

#### Step 6: Verify Bob Is Blocked BEFORE Sharing (`403 Forbidden`)
```fish
curl -s "http://localhost:8080/api/v1/shares/$JPG_ID/preview" \
  -H "Authorization: Bearer $BOB_TOKEN" | jq
```

#### Step 7: Share All 4 Media Files With Bob as `READ` Only
```fish
for fid in $JPG_ID $MP4_ID $MP3_ID $PDF_ID
  curl -s -X POST "http://localhost:8080/api/v1/shares/$fid" \
    -H "Authorization: Bearer $ALICE_TOKEN" \
    -H "Content-Type: application/json" \
    -d '{"targetUsername":"bob","permission":"READ"}' | jq '.message'
end
```

#### Step 8: Verify Bob CAN Preview (`200`/`206`) But CANNOT Download (`403`)
```fish
# Bob READ preview on PDF -> expect HTTP 200 OK + Content-Disposition: inline
curl -s -I "http://localhost:8080/api/v1/shares/$PDF_ID/preview" \
  -H "Authorization: Bearer $BOB_TOKEN" 

# Bob READ preview on MP3 with Range -> expect HTTP 206 Partial Content
curl -s -I "http://localhost:8080/api/v1/shares/$MP3_ID/preview" \
  -H "Authorization: Bearer $BOB_TOKEN" \
  -H "Range: bytes=0-1023"

# Bob tries /download with READ only -> expect HTTP 403 Forbidden!
curl -s "http://localhost:8080/api/v1/shares/$PDF_ID/download" \
  -H "Authorization: Bearer $BOB_TOKEN" | jq
```

#### Step 9: Visual Test in Browser (`viewer.html`)
1. Print tokens to copy:
   - `echo $ALICE_TOKEN`
   - `echo $BOB_TOKEN`
2. Open **`http://localhost:8080/viewer.html`** in Chrome.
3. Paste each UUID (`JPG_ID`, `MP4_ID`, `MP3_ID`, `PDF_ID`) with **Alice's JWT** (owner) and then **Bob's JWT** (`READ` share), clicking **Load Preview**.
4. Confirm:
   - **JPG** renders in `<img>` (not draggable)
   - **MP4** plays in `<video>` with download button hidden
   - **MP3** plays in `<audio>` with download button hidden
   - **PDF** renders in `<iframe>` with `#toolbar=0`
   - **SVG** prints red `HTTP 403` XSS block message!

#### Step 10: Prove `download_count` Stayed `0` in PostgreSQL
```fish
docker exec -it (docker ps -qf "ancestor=postgres:16-alpine") psql -U vault_user -d filevault_db \
  -c "SELECT filename, actual_mime_type, download_count FROM user_files WHERE id IN ('$JPG_ID', '$MP4_ID', '$MP3_ID', '$PDF_ID');"
```
> **Expected Output**: `download_count = 0` for every previewed file!

---

### Demo 10: Expiring Share Links (`410 Gone`) & Live `@EnableAsync` Audit Trail (`IDEA #12`)
**Goal**: Prove Flyway `V2__add_share_expiry.sql` applied cleanly, time-limited shares work before expiry (`200 OK`) and automatically expire (`410 Gone`), and `@EnableAsync` `AuditService` logs events on a background thread viewable via `psql` or `GET /api/v1/admin/audit-logs`.

#### Step 1: Login Alice & Bob and Grab a Safe Non-SVG File UUID (`fish`)
```fish
set ALICE_TOKEN (curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","password":"Password123!"}' | jq -r '.data.accessToken')

set BOB_TOKEN (curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"bob","password":"Password123!"}' | jq -r '.data.accessToken')

# Sanity check: both lengths must be ~200+ (never 0 or 4!)
echo "ALICE="(string length "$ALICE_TOKEN")" BOB="(string length "$BOB_TOKEN")

# Pick a non-SVG file so XSS block doesn't mask expiry behavior
set FILE_ID (curl -s "http://localhost:8080/api/v1/files" \
  -H "Authorization: Bearer $ALICE_TOKEN" | jq -r '.data[] | select(.filename!="xss_test.svg") | .id' | head -n 1)
echo "FILE_ID=$FILE_ID"
```

#### Step 2: Share With a 15-Second Expiry & Verify `200` $\rightarrow$ `410 Gone`
```fish
# Generate UTC ISO-8601 timestamp 15 seconds in the future
set EXPIRES_AT (date -u -d "+15 seconds" +"%Y-%m-%dT%H:%M:%SZ")

# Grant READ access expiring in 15s
curl -s -X POST "http://localhost:8080/api/v1/shares/$FILE_ID" \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H "Content-Type: application/json" \
  -d "{\"targetUsername\":\"bob\",\"permission\":\"READ\",\"expiresAt\":\"$EXPIRES_AT\"}" | jq

# 1. Immediately preview as Bob -> expect 200 OK
curl -s -o /dev/null -w "Before expiry HTTP: %{http_code}\n" \
  "http://localhost:8080/api/v1/shares/$FILE_ID/preview" \
  -H "Authorization: Bearer $BOB_TOKEN"

# 2. Wait 16 seconds and retry -> expect 410 Gone!
sleep 16
curl -s "http://localhost:8080/api/v1/shares/$FILE_ID/preview" \
  -H "Authorization: Bearer $BOB_TOKEN" | jq

# 3. Confirm expired share is hidden from Bob's /shared-with-me list
curl -s "http://localhost:8080/api/v1/shares/shared-with-me" \
  -H "Authorization: Bearer $BOB_TOKEN" | jq
```

#### Step 3: Verify Past Expiry Validation (`400 Bad Request`)
```fish
curl -s -X POST "http://localhost:8080/api/v1/shares/$FILE_ID" \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"targetUsername":"bob","permission":"READ","expiresAt":"2020-01-01T00:00:00Z"}' | jq
```
> **Expected Output**: `400 Bad Request` (`"Expiration timestamp must be in the future"`).

#### Step 4: Verify Live Async Audit Logs (`psql` & Admin REST Endpoint)
```fish
# Option A: Query PostgreSQL directly
docker exec -it (docker ps -qf "ancestor=postgres:16-alpine") psql -U vault_user -d filevault_db \
  -c "SELECT action, file_id, details, timestamp FROM audit_logs ORDER BY timestamp DESC LIMIT 10;"

# Option B: Call Admin REST endpoint (requires ROLE_ADMIN JWT in $ADMIN_TOKEN)
curl -s "http://localhost:8080/api/v1/admin/audit-logs?page=0&size=10" \
  -H "Authorization: Bearer $ADMIN_TOKEN" | jq
```

#### Step 5: Swagger UI Walkthrough (`http://localhost:8080/swagger-ui/index.html`)
1. **Login & Authorize as Alice**:
   - Execute `POST /api/v1/auth/login` with Alice's credentials $\rightarrow$ copy `accessToken` $\rightarrow$ click **Authorize** and paste it.
   - Execute `GET /api/v1/files` $\rightarrow$ copy a non-SVG file's `id`.
2. **Test Past-Date Rejection (`400`) & Future Expiry (`201`)**:
   - Expand **`POST /api/v1/shares/{fileId}`** $\rightarrow$ paste `fileId` and body:
     ```json
     { "targetUsername": "bob", "permission": "READ", "expiresAt": "2020-01-01T00:00:00Z" }
     ```
     $\rightarrow$ **Execute** $\rightarrow$ verify **`400 Bad Request`**.
   - Now replace `expiresAt` with a UTC timestamp **1 minute in the future** (e.g., `2026-12-16T13:20:00Z`) $\rightarrow$ **Execute** $\rightarrow$ verify **`201 Created`**.
3. **Switch to Bob (`Authorize` $\rightarrow$ `Logout` $\rightarrow$ paste Bob's JWT)**:
   - Execute **`GET /api/v1/shares/{fileId}/preview`** *before* the 1-minute mark $\rightarrow$ verify **`200 OK`** (Swagger renders image/PDF/text inline!).
   - Wait until after `expiresAt` $\rightarrow$ click **Execute** again $\rightarrow$ verify **`410 Gone`** (`"This share link has expired"`), and **`GET /api/v1/shares/shared-with-me`** omits the expired share.
4. **Inspect Audit Logs as Admin**:
   - Login as an `ROLE_ADMIN` user, click **Authorize**, and execute **`GET /api/v1/admin/audit-logs`** $\rightarrow$ verify `FILE_SHARE` and `FILE_PREVIEW` entries appear!

> **What to say**: *"Flyway `V2` evolved `file_shares` with a partial index on `expires_at`, `@Future` rejects invalid timestamps at the boundary, expired grants return `410 Gone`, and `@EnableAsync` + `@Async` offload audit writes off Tomcat's HTTP thread."*

---

### Demo 11: CAS Upload Concurrency Race Protection & `Idempotency-Key` (`IDEA #28`)
**Goal**: Prove retried uploads with the same `Idempotency-Key` return the **exact same `file.id`** without creating duplicates or double-charging quota, and verify `idempotency_keys` in PostgreSQL.

#### Step 1: Test `Idempotency-Key` Retry (`fish` + `curl`)
```fish
set ALICE_TOKEN (curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","password":"Password123!"}' | jq -r '.data.accessToken')

echo "Idempotency test "(date) > /tmp/idem_demo.txt

# 1. First upload with Idempotency-Key
curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H "Idempotency-Key: idem-demo-001" \
  -F "file=@/tmp/idem_demo.txt" | jq '.data.file.id'

# 2. Retry the EXACT same upload with the SAME Idempotency-Key -> returns identical UUID!
curl -s -X POST http://localhost:8080/api/v1/files/upload \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H "Idempotency-Key: idem-demo-001" \
  -F "file=@/tmp/idem_demo.txt" | jq '.data.file.id'
```

#### Step 2: Verify `idempotency_keys` in PostgreSQL
```fish
docker exec -it (docker ps -qf "ancestor=postgres:16-alpine") psql -U vault_user -d filevault_db \
  -c "SELECT idempotency_key, file_id, deduplicated, created_at FROM idempotency_keys;"
```

#### Step 3: Swagger UI Walkthrough (`http://localhost:8080/swagger-ui/index.html`)
1. Authorize as `alice` via `POST /api/v1/auth/login` + **Authorize**.
2. Expand **`POST /api/v1/files/upload`** $\rightarrow$ **Try it out** $\rightarrow$ enter `Idempotency-Key: swagger-retry-1`, pick any file, click **Execute** (note `data.file.id`).
3. Click **Execute** a second time with the **same** `Idempotency-Key: swagger-retry-1` $\rightarrow$ confirm the **exact same `data.file.id`** is returned without `409 Conflict` or extra quota used!

> **What to say**: *"PostgreSQL `INSERT ... ON CONFLICT DO UPDATE RETURNING reference_count` eliminates simultaneous new-hash crashes and Java lost updates across multiple app nodes, `@Lock(PESSIMISTIC_WRITE)` serializes deletes per content row, and `(user_id, idempotency_key)` makes upload retries safe even across server restarts."*

---

### Demo 12: Redis Distributed Caching (`@Cacheable` / `@CacheEvict`) & Distributed Rate Limiting (`IDEA #17`)
**Goal**: Prove Bucket4j token buckets and `AdminService.getSystemStorageStats()` live inside Redis (`filevault_redis`) as JSON with a 60-second TTL, and immediately evict on file upload/delete.

#### Step 1: Verify Rate-Limit Buckets & Cached Stats in Redis (`fish`)
```fish
# 1. Login as Admin (creates/updates Bucket4j key in Redis)
set ADMIN_TOKEN (curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"admin2","password":"AdminPassword123!"}' | jq -r '.data.accessToken')

# 2. Fetch system stats (Cache Miss -> queries PostgreSQL, caches JSON in Redis for 60s)
#    Run redis-cli immediately so the 60s TTL hasn't expired!
curl -s "http://localhost:8080/api/v1/admin/stats" \
  -H "Authorization: Bearer $ADMIN_TOKEN" | jq; \
docker exec -it filevault_redis redis-cli keys '*'; \
docker exec -it filevault_redis redis-cli ttl "systemStats::SimpleKey []"
```

#### Step 2: Verify `@CacheEvict` on File Upload
```fish
echo "cache evict check "(date) > /tmp/cache_evict.txt
curl -s -X POST "http://localhost:8080/api/v1/files/upload" \
  -H "Authorization: Bearer $ADMIN_TOKEN" \
  -F "file=@/tmp/cache_evict.txt" | jq '.data.file.id'

# Confirm systemStats key was immediately evicted from Redis!
docker exec -it filevault_redis redis-cli keys '*systemStats*'
```

#### Step 3: Swagger UI Walkthrough (`http://localhost:8080/swagger-ui/index.html`)
1. Authorize as `admin2` (`ROLE_ADMIN`).
2. Execute **`GET /api/v1/admin/stats`** twice — the second call hits Redis in `< 1 ms` with zero SQL queries.
3. Upload a file via **`POST /api/v1/files/upload`**, then re-run **`GET /api/v1/admin/stats`** — `totalUserFilesCount` increments immediately because `@CacheEvict` cleared the stale Redis entry!

> **What to say**: *"Moving Bucket4j from JVM `ConcurrentHashMap` to Redis Lua scripts keeps rate limits accurate across horizontal nodes and prevents IP memory leaks via TTL, while `@Cacheable(sync = true)` + `@CacheEvict` + 60s TTL protects PostgreSQL from repeated aggregation queries and Cache Stampedes."*

---

### Demo 13: HTTP Conditional Caching (`ETag` + `304 Not Modified` + `immutable`) (`IDEA #27`)
**Goal**: Prove `GET /api/v1/shares/public/{fileId}/download` emits the file's SHA-256 hash as a strong `ETag` + `immutable` header, and returns `304 Not Modified` with 0 body bytes when `If-None-Match` matches.

#### Step 1: Mark a File `PUBLIC` & Test `200` $\rightarrow$ `304 Not Modified` (`fish`)
```fish
set ALICE_TOKEN (curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","password":"Password123!"}' | jq -r '.data.accessToken')

set PUBLIC_ID (curl -s "http://localhost:8080/api/v1/files" \
  -H "Authorization: Bearer $ALICE_TOKEN" | jq -r '.data[0].id')

curl -s -X PATCH "http://localhost:8080/api/v1/shares/$PUBLIC_ID/visibility?visibility=PUBLIC" \
  -H "Authorization: Bearer $ALICE_TOKEN" | jq '.data.visibility'

# 1. First fetch -> HTTP 200 + ETag + Cache-Control: max-age=31536000, public, immutable
curl -s -I "http://localhost:8080/api/v1/shares/public/$PUBLIC_ID/download"

# 2. Conditional fetch with If-None-Match -> HTTP 304 Not Modified (0 body bytes!)
set ETAG (curl -s -I "http://localhost:8080/api/v1/shares/public/$PUBLIC_ID/download" | awk -F': ' '/^ETag:/ {print $2}' | tr -d '\r')
curl -s -I "http://localhost:8080/api/v1/shares/public/$PUBLIC_ID/download" -H "If-None-Match: $ETAG"
```

> **What to say**: *"Because CAS blobs are immutable under their SHA-256 digest, we reuse that hash as a strong `ETag` and emit `Cache-Control: max-age=31536000, public, immutable`—cutting repeat public download bandwidth to 0 bytes via `304 Not Modified`, while private `/preview` stays `no-store`."*
