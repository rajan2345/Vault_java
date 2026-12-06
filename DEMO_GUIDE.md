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
  -d '{"usernameOrEmail":"alice","password":"Password123!"}' | jq -r '.data.accessToken')

# 4. Login as Bob & save token
BOB_TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"usernameOrEmail":"bob","password":"Password123!"}' | jq -r '.data.accessToken')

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

*(Each time we implement a new feature from [IDEA.md](file:///home/rzn/Projects/filevault_java/IDEA.md), we will add its Demo section right below here!)*
