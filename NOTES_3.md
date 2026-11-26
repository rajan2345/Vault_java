# Spring Boot Through Building: Beginner's Comprehensive Project Guide (Part 4)

> ⚠️ **CRITICAL AGENT OPERATING DIRECTIVE**:
> - **DO NOT WRITE/CREATE/EDIT APPLICATION CODE FILES IN THE WORKSPACE.**
> - All application code, configuration snippets, SQL, and commands **MUST BE PROVIDED IN THE CHAT WINDOW ONLY** for manual review and insertion by the user.
> - The agent is strictly permitted to edit **ONLY** tracking and notes files: `ERROR_TRACKER.md`, `MISC.md` / `MISC_1.md`, `NOTES.md`, and active sequential notes files (currently **`NOTES_3.md`**), `PRODUCTION_SETUP_GUIDE.md`, `PROGRESS_TRACKER.md`, and `PROJECT_BLUEPRINT_AND_CONCEPTS.md`.
> - Do not run execution/build commands autonomously.

> 📌 *Note: This document is the active continuation of [NOTES_2.md](file:///home/rzn/Projects/filevault_java/NOTES_2.md), [NOTES_1.md](file:///home/rzn/Projects/filevault_java/NOTES_1.md), and [NOTES.md](file:///home/rzn/Projects/filevault_java/NOTES.md). It covers Phase 4 (User & Authentication Domain) onwards.*

---

## 🚦 Where We Are & What Comes Next

- **Completed**:
  - [x] Phase 1: Steps 1–4 (Build, Docker PostgreSQL, application.yaml, Flyway Schema)
  - [x] Phase 2: Steps 5–15 (Common Foundation, DTOs, Custom Exceptions, ExceptionHandler, HashUtils, MimeTypeDetector)
  - [x] Phase 3: Steps 16–23 (OpenAPI, StorageProperties, JwtTokenProvider, JwtAuthenticationFilter, CustomUserDetailsService, SecurityConfig, RateLimitService, RateLimitFilter)
  - [x] Step 24: `Role.java` (Role enum: ROLE_USER, ROLE_ADMIN)
  - [x] Step 25: `User.java` (User JPA Entity)
  - [x] Step 26: `UserRepository.java` (User database queries & CustomUserDetailsService wiring)
  - [x] Step 27: `UserProfileResponse.java` (User profile and quota DTO)
  - [x] Step 28: `StorageStatsResponse.java` (Deduplication savings statistics DTO)
  - [x] Step 29: `RegisterRequest.java` (Registration validation DTO)
  - [x] Step 30: `LoginRequest.java` (Login credentials DTO)
  - [x] Step 31: `AuthResponse.java` (JWT token envelope DTO)
  - [x] Step 32: `AuthService.java` (Authentication business logic & registration service)
  - [x] Step 33: `AuthController.java` (Auth REST endpoints /api/v1/auth — Phase 4 Complete!)
  - [x] Step 34: `FileContent.java` (Physical CAS file content entity)
  - [x] Step 35: `FileVisibility.java` (File visibility access control enum)
  - [x] Step 36: `Folder.java` (Hierarchical folder organization entity)
  - [x] Step 37: `UserFile.java` (Logical file metadata entity)
  - [x] Step 38: `FileContentRepository.java` (Physical CAS content queries by hash)
- **Continued in [NOTES_4.md](file:///home/rzn/Projects/filevault_java/NOTES_4.md)**:
  - Step 39: `UserFileRepository.java` and onwards.

---

## 💡 Core Concept: Data Transfer Objects (DTOs) & Why We Never Return Entities

### 1. The Real-World Analogy: The Public ID Badge vs. The Secret Personnel Dossier

Imagine visiting a company's front desk:
- When you ask to see an employee's information, the receptionist gives you a **Public ID Badge**:
  - Full Name: Alice
  - Department: Engineering
  - Email: alice@vault.com
- The receptionist **NEVER** hands you Alice's **Secret Government Personnel File** from the vault:
  - It contains her social security number, medical history, home address, and cryptographic security codes (`password_hash`).
- In backend software engineering:
  - The **`User` Entity** is the internal personnel dossier (contains `password_hash`, internal database relationships).
  - The **`UserProfileResponse` DTO** is the safe, sanitized public ID badge sent across the internet to the browser or mobile app.

---

### 2. Why Returning JPA Entities Directly to Clients is Dangerous

1. **Security Vulnerability (Credential Leakage)**:
   If a controller method returns `User` directly, Jackson will serialize every getter to JSON. The JSON response will include `"passwordHash": "$2a$12$e8Y..."`. Even though it is hashed, exposing password hashes to clients makes offline GPU dictionary attacks possible!
2. **Infinite Recursion / Circular References**:
   When entities have relationships (e.g. `User` has a list of `Folder`s, and each `Folder` points back to `User`), Jackson's JSON serializer will loop infinitely (`User -> Folder -> User -> Folder...`) until the application crashes with `java.lang.StackOverflowError`.
3. **Decoupling API Contracts from Database Schemas**:
   If you rename a column in PostgreSQL tomorrow, you don't want your mobile app or frontend React app to break. DTOs provide an immutable API contract that stays stable regardless of internal database changes.
4. **Calculated / Derived Convenience Fields**:
   A raw database row only has `storage_quota_bytes` and `used_storage_bytes`. But the frontend user wants to see:
   - `availableStorageBytes` (`quota - used`)
   - `usagePercentage` (`used / quota * 100`)
   DTOs allow us to calculate and package these metrics conveniently in one clean JSON payload.

---

### 3. Comparison Table: `User` Entity vs. `UserProfileResponse` DTO

| Feature | JPA Entity (`User.java`) | Response DTO (`UserProfileResponse.java`) |
| :--- | :--- | :--- |
| **Layer** | Persistence Layer (PostgreSQL database row). | Web / Presentation Layer (Public JSON API response). |
| **Annotations** | `@Entity`, `@Table`, `@Id`, `@Column`. | `@Getter`, `@Builder`, `@AllArgsConstructor`. |
| **Contains `password_hash`?** | **YES** (mandatory for login verification). | **NEVER** (completely stripped for security). |
| **Calculated Fields** | Raw columns only. | Computes `availableStorageBytes` and `usagePercentage`. |
| **JSON Serialization** | Dangerous (risks leaks, lazy load crashes). | Safe, lightweight, and tailored for frontends. |

---

## 📁 File 27: `filevault/src/main/java/com/filevault/modules/user/dto/UserProfileResponse.java`

### What is this file?
A Data Transfer Object (DTO) that returns safe, sanitized user account information and storage quota statistics to authenticated clients.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Getter`: Generates getter methods for Jackson JSON serialization.
- `@AllArgsConstructor`: Generates a constructor with all fields.
- `@Builder`: Provides a clean Builder pattern for constructing responses.

#### Fields:
- `id`: The user's UUID.
- `username`: Login handle.
- `email`: Contact email address.
- `role`: The user's role (`ROLE_USER` or `ROLE_ADMIN`).
- `storageQuotaBytes`: The user's max storage limit (10 MB).
- `usedStorageBytes`: Bytes currently used.
- `availableStorageBytes`: Remaining free storage in bytes (`storageQuotaBytes - usedStorageBytes`).
- `usagePercentage`: Percentage of quota consumed (formatted with 2 decimal places).
- `createdAt`: When the account was created.

#### Static Factory Method: `fromEntity(User user)`:
- Takes a `User` entity from PostgreSQL.
- Calculates remaining bytes and percentage.
- Strips `passwordHash`.
- Assembles and returns the sanitized `UserProfileResponse` object using the Builder pattern.

---

## 💡 Core Concept: Content-Addressable Storage (CAS) Deduplication Analytics

### 1. The Real-World Analogy: The Community Library vs. Buying 100 Copies

Imagine a college course with 100 students:
- Each student needs a copy of a 500-page physics textbook.
- **Traditional Cloud Storage (Naive)**:
  - If 100 students upload their textbook to the cloud, the server writes the exact same 50 MB PDF to disk 100 times.
  - Disk used: $100 \times 50\text{ MB} = 5,000\text{ MB} = 5\text{ GB}$.
  - Result: 98% of the disk space is wasted on pure duplication!
- **Content-Addressable Storage (Our File Vault)**:
  - The first student uploads the textbook. We calculate its SHA-256 hash and save the 50 MB file once (`ref_count = 1`).
  - When the other 99 students upload the identical textbook, our vault sees the identical SHA-256 hash.
  - The vault **does not write to disk again**! It simply increments `ref_count = 100` and creates logical metadata pointers (`user_files`) for each student.
  - Physical disk used: **only 50 MB**!
  - Disk saved: **4,950 MB (4.95 GB)**!

---

### 2. Logical Storage vs. Physical Storage

To present this efficiency to users and administrators, we define key storage metrics:
1. **Total Logical Bytes**:
   The sum of all files the user(s) believe they have uploaded.
   *Example*: 10 files of 5 MB each = 50 MB logical.
2. **Total Physical Bytes**:
   The actual disk space consumed by unique SHA-256 blobs in the physical CAS layer (`file_contents`).
   *Example*: If 4 of those files were identical duplicates, only 7 physical files exist = 35 MB physical.
3. **Total Saved Bytes**:
   $\text{Saved Bytes} = \text{Logical Bytes} - \text{Physical Bytes} = 50\text{ MB} - 35\text{ MB} = 15\text{ MB}$.
4. **Deduplication Ratio**:
   $\text{Ratio} = \frac{\text{Logical Bytes}}{\text{Physical Bytes}} = \frac{50}{35} = 1.43\times$ efficiency.
   (If physical bytes = 0, ratio = 1.0x).
5. **Savings Percentage**:
   $\text{Percentage} = \frac{\text{Saved Bytes}}{\text{Logical Bytes}} \times 100 = \frac{15}{50} \times 100 = 30.0\%$.

---

## 📁 File 28: `filevault/src/main/java/com/filevault/modules/user/dto/StorageStatsResponse.java`

### What is this file?
A Data Transfer Object (DTO) returning deduplication efficiency statistics and storage metrics. Used both by regular users (to see their individual quota and savings) and by administrators (to evaluate system-wide deduplication ROI).

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Getter`: Generates getter methods for Jackson JSON serialization.
- `@Builder`: Provides Builder pattern for constructing responses.
- `@AllArgsConstructor`: Generates a full-arguments constructor.

#### Fields:
- `totalLogicalBytes`: Cumulative size of all files referenced by the user.
- `totalPhysicalBytes`: Actual disk space consumed by unique blobs.
- `totalSavedBytes`: Bytes saved through Content-Addressable Storage deduplication.
- `deduplicationRatio`: Storage efficiency multiplier (e.g. `2.5` means 2.5x efficiency).
- `savingsPercentage`: Percentage of storage saved relative to logical size (0.0% to 99.9%).
- `totalUserFilesCount`: Number of logical files visible to the user.
- `totalUniqueFilesCount`: Number of unique physical blobs stored on disk.

#### Static Factory Method: `of(...)`:
- Accepts raw counts and bytes (`logicalBytes`, `physicalBytes`, `userFilesCount`, `uniqueFilesCount`).
- Safely calculates `savedBytes`, `deduplicationRatio`, and `savingsPercentage` handling edge cases (e.g. division by zero when storage is empty).
- Assembles and returns the immutable `StorageStatsResponse` object.

---

## 💡 Core Concept: Input Validation & Defensive API Design (`jakarta.validation`)

### 1. The Real-World Analogy: The Embassy Visa Application Screener

Imagine an applicant submitting a visa form at an embassy window:
- If the applicant leaves their name blank, writes `"xyz"` for their email address, or provides a 2-character password, the front-desk screener immediately flags the form with red ink:
  - *"Username is required."*
  - *"Invalid email format."*
  - *"Password must be at least 8 characters."*
- The screener rejects the invalid form right at the window in 1 second.
- They **NEVER** send a broken form to the ambassador or file it in the national archive.
- In Spring Boot:
  - The **`RegisterRequest` DTO** with `jakarta.validation` annotations is that front-desk screener.
  - It catches malformed or malicious inputs **before** any database query or password hashing occurs!

---

### 2. The Defense-in-Depth Principle

Why do we validate input in the DTO if our database table already has `NOT NULL` and `CHECK` constraints?
1. **Saving Expensive Database Resources**:
   Hashing a password with BCrypt (12 cost rounds) is deliberately CPU-intensive. If an applicant submits a blank password or an invalid email, running BCrypt and querying PostgreSQL is a complete waste of server CPU cycles!
2. **Clear, Friendly Field-by-Field Errors**:
   If an invalid value hits PostgreSQL, the database throws an unformatted SQL exception (`PSQLException: ERROR: value too long for type character varying(50)`).
   With Bean Validation, Spring's `@Valid` intercepts the request and our `GlobalExceptionHandler` (Step 13) formats it into a clean RFC 7807 JSON error map:
   ```json
   {
     "status": 400,
     "error": "Bad Request",
     "message": "Validation failed for request",
     "validationErrors": {
       "email": "Email must be a valid email address",
       "password": "Password must be between 8 and 100 characters"
     }
   }
   ```
   Frontends can highlight the specific input fields in red for the user.

---

### 3. Key Validation Annotations Explained

1. **`@NotBlank`**:
   - Stricter than `@NotNull` and `@NotEmpty`.
   - Rejects `null`, empty string `""`, and whitespace-only strings `"   "`.
2. **`@Size(min = ..., max = ...)`**:
   - Enforces length boundaries.
   - For username: `3` to `50` chars (matches PostgreSQL `VARCHAR(50)`).
   - For password: `8` to `100` chars (prevents weak passwords, caps at 100 to prevent DoS attacks against the BCrypt algorithm).
3. **`@Pattern(regexp = ...)`**:
   - Enforces safe characters (`^[a-zA-Z0-9_-]+$`).
   - Prevents XSS, path traversal characters (`../`), or control characters in usernames.
4. **`@Email`**:
   - Ensures the email complies with standard RFC 5322 email syntax (e.g. `user@example.com`).

---

## 📁 File 29: `filevault/src/main/java/com/filevault/modules/auth/dto/RegisterRequest.java`

### What is this file?
A Data Transfer Object (DTO) capturing user registration inputs from client HTTP `POST /api/v1/auth/register` requests, equipped with declarative Bean Validation constraints.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Getter`, `@Setter`: Generates getters and setters for Jackson JSON deserialization.
- `@NoArgsConstructor`, `@AllArgsConstructor`: Constructors for framework serialization.
- `@Builder`: Provides Builder pattern for constructing test instances.

#### Fields:
- `username`:
  - `@NotBlank(message = "Username is required")`
  - `@Size(min = 3, max = 50, message = "Username must be between 3 and 50 characters")`
  - `@Pattern(regexp = "^[a-zA-Z0-9_-]+$", message = "Username can only contain alphanumeric characters, underscores, and hyphens")`
- `email`:
  - `@NotBlank(message = "Email is required")`
  - `@Email(message = "Email must be a valid email address")`
  - `@Size(max = 255, message = "Email cannot exceed 255 characters")`
- `password`:
  - `@NotBlank(message = "Password is required")`
  - `@Size(min = 8, max = 100, message = "Password must be between 8 and 100 characters")`

---

## 💡 Core Concept: Authentication Credentials Transfer (`LoginRequest`)

### 1. The Real-World Analogy: Presenting Your Keycard at the Gate
Imagine entering a secure office building:
- When you first register as a new employee, HR collects your full file: Name, Email, Password, Department (`RegisterRequest`).
- But once you are hired and return to the office every morning, you don't resubmit your entire biography. You only present two simple credentials at the gate:
  - **Who are you?** (`username`)
  - **What is your secret?** (`password`)
- In backend software, **`LoginRequest`** is the minimal, lightweight credentials packet sent to `POST /api/v1/auth/login`.

---

### 2. Validation Philosophy for Login vs. Registration

Why does `LoginRequest` have simpler validation rules than `RegisterRequest`?
1. **Registration (`RegisterRequest`)**:
   - Enforces strict rules: `@Size(min = 8)`, `@Pattern` on usernames, `@Email`.
   - Goal: Ensure account data meets security and database standards *before* creating the account.
2. **Login (`LoginRequest`)**:
   - Only validates `@NotBlank`.
   - Goal: Reject empty requests immediately without hitting the database, but let the `AuthenticationManager` verify the credentials against the database hash.
   - Why not enforce `@Size(min = 8)` on login? If the system's password policies ever change in the future, login endpoints should never preemptively block older accounts with legacy passwords from logging in!

---

## 📁 File 30: `filevault/src/main/java/com/filevault/modules/auth/dto/LoginRequest.java`

### What is this file?
A Data Transfer Object (DTO) capturing user credentials from client HTTP `POST /api/v1/auth/login` requests.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Getter`, `@Setter`: Generates getters and setters for Jackson JSON deserialization.
- `@NoArgsConstructor`, `@AllArgsConstructor`: Constructors required by Jackson and frameworks.
- `@Builder`: Provides Builder pattern for constructing test instances.

#### Fields:
- `username`:
  - `@NotBlank(message = "Username is required")`: Prevents empty, null, or whitespace-only username submissions.
- `password`:
  - `@NotBlank(message = "Password is required")`: Prevents empty, null, or whitespace-only password submissions.

---

## 💡 Core Concept: The Authentication Response Envelope (`AuthResponse`)

### 1. The Real-World Analogy: The Airport Boarding Pass & Traveler Welcome Packet
Imagine checking in at an airline counter:
- You present your passport and ticket (`LoginRequest`).
- The airline agent verifies your identity and hands you a **Boarding Pass & Welcome Packet**:
  1. **The Boarding Pass (The JWT Access Token)**: A compact, digitally signed pass (`accessToken`). You show this barcode at every security gate, lounge, and boarding door.
  2. **The Scheme (`tokenType = "Bearer"`)**: Tells the gatekeeper: *"Anyone holding this physical pass is authorized to board."*
  3. **The Departure Window (`expiresIn`)**: Tells you how many seconds this pass remains valid before boarding closes.
  4. **The Traveler Profile (`UserProfileResponse`)**: Your name, seat assignment, loyalty status, and luggage weight quota (`user`).
- By returning **both the token AND the user profile** in a single payload, the client application (React, mobile app) doesn't have to make a wasteful second HTTP request just to find out: *"What is my username? What is my storage quota?"*

---

### 2. Anatomy of `AuthResponse`

When a client calls `POST /api/v1/auth/login` or `POST /api/v1/auth/register`, they receive this clean JSON envelope:
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJhbGljZSIs...",
  "tokenType": "Bearer",
  "expiresIn": 86400,
  "user": {
    "id": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
    "username": "alice",
    "email": "alice@vault.com",
    "role": "ROLE_USER",
    "storageQuotaBytes": 10485760,
    "usedStorageBytes": 0,
    "availableStorageBytes": 10485760,
    "usagePercentage": 0.0,
    "createdAt": "2026-11-23T17:35:00Z"
  }
}
```

---

## 📁 File 31: `filevault/src/main/java/com/filevault/modules/auth/dto/AuthResponse.java`

### What is this file?
A Data Transfer Object (DTO) returned upon successful user registration and login. Bundles the cryptographically signed JWT Bearer access token, expiration lifespan, and sanitized user profile metadata.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Getter`: Enables Jackson JSON serialization of all fields.
- `@AllArgsConstructor`: Full-arguments constructor.
- `@Builder`: Provides Builder pattern for constructing response objects.

#### Fields:
- `accessToken`: The raw cryptographic JWT string signed via HMAC-SHA256.
- `tokenType`: Fixed authorization scheme string (defaults to `"Bearer"` per RFC 6750).
- `expiresIn`: Token lifespan duration in seconds (matches `filevault.jwt.expiration-ms` divided by 1,000).
- `user`: The sanitized `UserProfileResponse` DTO containing user identity, roles, and storage quotas.

#### Static Factory Method: `of(...)`:
- Convenience constructor taking `accessToken`, `expiresIn`, and `user`.
- Sets `tokenType = "Bearer"` automatically.

---

## 💡 Core Concept: The Service Layer & Business Logic Orchestration

### 1. The Real-World Analogy: The Restaurant Kitchen Hierarchy

In software architecture, we separate concerns into distinct layers:
```text
┌─────────────────────────────────────────────────────────────┐
│ 1. Controller Layer (The Waiter)                            │
│    - Takes the customer's order (HTTP Request)              │
│    - Checks if the order is written legibly (@Valid)        │
│    - Hands the order slip to the Kitchen                    │
│    - Brings the cooked dish back to the customer (JSON)     │
├─────────────────────────────────────────────────────────────┤
│ 2. Service Layer (The Head Chef - "AuthService")            │
│    - The BRAIN of the restaurant                            │
│    - Enforces recipes, health rules, and business logic     │
│    - Checks inventory: "Is this username already taken?"    │
│    - Hashes the password: "Cook and season the meat"        │
│    - Allocates storage quota: "Portion the side dishes"     │
│    - Mints the JWT token: "Plate the meal and stamp receipt"│
├─────────────────────────────────────────────────────────────┤
│ 3. Repository Layer (The Storage Pantry / Fridge)           │
│    - Pure data storage (PostgreSQL Database)                │
│    - Holds the raw ingredients (Rows in the `users` table)  │
│    - "Give me user Alice", "Save this new user"             │
└─────────────────────────────────────────────────────────────┘
```

> **Golden Rule of Spring Boot**:
> - **Controllers** should be *dumb* — they only handle HTTP routing and return responses.
> - **Repositories** should be *dumb* — they only execute database queries.
> - **Services** are the *geniuses* — all business rules, security verifications, transactions, and calculations live in `@Service` classes!

---

### 2. The Spring Security Authentication Handshake Explained

How does user login actually happen under the hood when `authService.login(request)` is called?

```text
┌────────────────────────────────────────────────────────────────────────┐
│               THE SPRING SECURITY LOGIN HANDSHAKE SEQUENCE             │
└────────────────────────────────────────────────────────────────────────┘

  [Client]  ─── 1. POST /api/v1/auth/login { username, password } ───► [AuthController]
                                                                               │
                                                                       2. Calls login()
                                                                               ▼
                                                                        [AuthService]
                                                                               │
               3. authenticationManager.authenticate(                          │
                    new UsernamePasswordAuthenticationToken(user, pass))       │
                                                                               ▼
                                                                   [AuthenticationManager]
                                                                               │
                                                   4. Delegates to             ▼
                                                                  [DaoAuthenticationProvider]
                                                                               │
                     5. userDetailsService.loadUserByUsername()                │
                                                                               ▼
                                                                  [CustomUserDetailsService]
                                                                               │
                                         6. Queries DB                         ▼
                                                                    [UserRepository (SQL)]
                                                                               │
                                 7. Returns User Entity                        ▼
                                         (with BCrypt password_hash)
                                                                               │
                     8. passwordEncoder.matches(rawPassword, hash)             ▼
                     ┌──────────────────────────────────────────────┐
                     │ BCrypt matches?                              │
                     │  - NO  ──► Throws BadCredentialsException    │
                     │  - YES ──► Returns Authenticated Principal   │
                     └──────────────────────────────────────────────┘
                                                                               │
                         9. Generates JWT Token                                ▼
                                                                      [JwtTokenProvider]
                                                                               │
  [Client]  ◄── 10. Returns AuthResponse { token, user profile } ──────────────┘
```

---

### 3. Database Transactions with `@Transactional`

In `AuthService`, we annotate our methods with `@Transactional`:

1. **`@Transactional` on `register(...)`**:
   - Ensures **Atomicity** (the "A" in ACID).
   - If user registration involves multiple steps (checking duplicates, inserting user row, allocating folders), and anything fails mid-way, Spring automatically **rolls back** the database transaction so no corrupted partial data is left in PostgreSQL!
2. **`@Transactional(readOnly = true)` on `login(...)` and `getCurrentUserProfile(...)`**:
   - Informs Hibernate and PostgreSQL that this operation will only read data, never modify it.
   - **Performance Optimization**: Hibernate skips creating "dirty-checking" memory snapshots, saving CPU cycles and reducing memory usage significantly.

---

## 📁 File 32: `filevault/src/main/java/com/filevault/modules/auth/service/AuthService.java`

### What is this file?
The central authentication and registration business service. Orchestrates user uniqueness validation, BCrypt password hashing, quota provisioning, Spring Security authentication, and JWT token issuance.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Slf4j`: Generates an SLF4J logger (`log.info()`, `log.warn()`).
- `@Service`: Registers this class as a Spring-managed service bean in the IoC container.
- `@RequiredArgsConstructor`: Lombok generates a constructor for all `private final` fields, enabling clean **constructor-based dependency injection**.

#### Injected Dependencies:
- `UserRepository userRepository`: Queries and persists user records in PostgreSQL.
- `PasswordEncoder passwordEncoder`: Hashes plain text passwords using BCrypt with strength 12.
- `AuthenticationManager authenticationManager`: Spring Security's central engine for credential verification.
- `JwtTokenProvider jwtTokenProvider`: Issues and signs HMAC-SHA256 JWT access tokens.
- `StorageProperties storageProperties`: Provides configurable default user storage quota (10 MB) and token expiration duration.

#### Key Methods:

1. **`register(RegisterRequest request)`**:
   - **Step 1: Uniqueness Verification**: Checks `existsByUsername` and `existsByEmail`. If either exists, throws an `AppException(..., HttpStatus.CONFLICT)`.
   - **Step 2: Password Hashing**: Encodes raw password via `passwordEncoder.encode(request.getPassword())`.
   - **Step 3: User Entity Assembly**: Builds `User` with `ROLE_USER`, default quota (from `storageProperties.getQuota().getDefaultUserQuotaBytes()`), and initial `usedStorageBytes = 0`.
   - **Step 4: Persistence**: Saves the entity to PostgreSQL via `userRepository.save(user)`.
   - **Step 5: JWT Token Minting**: Calls `jwtTokenProvider.generateToken(user.getUsername(), user.getRole().name())`.
   - **Step 6: Return Response**: Packages token and `UserProfileResponse.fromEntity(user)` into `AuthResponse.of(...)`.

2. **`login(LoginRequest request)`**:
   - **Step 1: Credential Verification**: Invokes `authenticationManager.authenticate(...)`. If credentials do not match, Spring Security automatically throws `BadCredentialsException`.
   - **Step 2: Fetch User Entity**: Retrieves `User` from PostgreSQL by username.
   - **Step 3: Issue Token**: Mints a fresh JWT token for the authenticated user.
   - **Step 4: Return Envelope**: Returns `AuthResponse.of(...)`.

3. **`getCurrentUserProfile(String username)`**:
   - Queries `userRepository.findByUsername(username)`.
   - Converts the entity to a safe `UserProfileResponse` DTO via `fromEntity(...)`.

---

## 💡 Core Concept: The REST Controller Layer & HTTP Contracts (`AuthController`)

### 1. The Real-World Analogy: The Front-Desk Receptionist / Head Waiter

Imagine walking into a premier restaurant or a high-security vault:
- You don't walk into the kitchen or the bank safe yourself.
- You speak with the **Front-Desk Receptionist (The Controller)**:
  - The receptionist greets you politely at a specific door (`@RequestMapping("/api/v1/auth")`).
  - They check if your forms are filled out correctly (`@Valid`). If you left a field blank, they stop you immediately and say: *"Please complete line 3"* (RFC 7807 Bad Request 400).
  - Once your form is valid, the receptionist hands the form to the **Back-Office Vault Manager (The Service)**.
  - When the manager finishes, the receptionist hands you a neat, sealed envelope (`ApiResponse<T>`) along with an official status stamp: `201 Created` or `200 OK`.

---

### 2. Anatomy of a Production REST Controller

```text
┌────────────────────────────────────────────────────────────────────────┐
│                        ANATOMY OF AUTHCONTROLLER                       │
├────────────────────────────┬───────────────────────────────────────────┤
│ Annotation                 │ What it Does                              │
├────────────────────────────┼───────────────────────────────────────────┤
│ @RestController            │ Combines @Controller + @ResponseBody.     │
│                            │ Return values are automatically serialized│
│                            │ into JSON by Jackson!                     │
├────────────────────────────┼───────────────────────────────────────────┤
│ @RequestMapping            │ Base URL route prefix for all endpoints   │
│ ("/api/v1/auth")           │ in this class.                            │
├────────────────────────────┼───────────────────────────────────────────┤
│ @RequiredArgsConstructor   │ Lombok auto-generates constructor for all │
│                            │ private final fields (Dependency Inject). │
├────────────────────────────┼───────────────────────────────────────────┤
│ @Tag(name = "Auth", ...)   │ OpenAPI 3 / Swagger documentation group.  │
├────────────────────────────┼───────────────────────────────────────────┤
│ @PostMapping("/register")  │ Routes HTTP POST requests to this method. │
├────────────────────────────┼───────────────────────────────────────────┤
│ @Valid                     │ Triggers Jakarta Bean Validation on the   │
│                            │ incoming JSON body (e.g. checks @NotBlank)│
├────────────────────────────┼───────────────────────────────────────────┤
│ @RequestBody               │ Jackson deserializes incoming JSON stream │
│                            │ into a Java DTO object.                   │
├────────────────────────────┼───────────────────────────────────────────┤
│ ResponseEntity<T>          │ Allows explicit control over HTTP status  │
│                            │ codes (e.g. 201 Created vs 200 OK).       │
└────────────────────────────┴───────────────────────────────────────────┘
```

---

### 3. Endpoints Provided by `AuthController`

| HTTP Method | Route | Request Body | Response Body | HTTP Status | Auth Required? |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **POST** | `/api/v1/auth/register` | `RegisterRequest` | `ApiResponse<AuthResponse>` | `201 Created` | **No (Public)** |
| **POST** | `/api/v1/auth/login` | `LoginRequest` | `ApiResponse<AuthResponse>` | `200 OK` | **No (Public)** |
| **GET** | `/api/v1/auth/me` | *None* | `ApiResponse<UserProfileResponse>` | `200 OK` | **Yes (Bearer JWT)** |

---

## 📁 File 33: `filevault/src/main/java/com/filevault/modules/auth/controller/AuthController.java`

### What is this file?
The public REST controller exposing HTTP API endpoints for user account registration, login authentication, and retrieving the current user's profile.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@RestController`: Marks this class as a Spring REST controller where handler methods return domain objects directly serialized to JSON.
- `@RequestMapping("/api/v1/auth")`: Mounts all endpoints under the `/api/v1/auth` path prefix.
- `@RequiredArgsConstructor`: Injects `AuthService` via constructor injection.
- `@Tag(name = "Authentication", description = "...")`: Swagger / OpenAPI documentation tag grouping auth endpoints together in interactive UI.

#### Injected Dependencies:
- `AuthService authService`: The business service executing registration, password hashing, and token issuance.

#### Methods:

1. **`register(@Valid @RequestBody RegisterRequest request)`**:
   - Accepts validated registration JSON.
   - Delegates to `authService.register(request)`.
   - Returns `ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response, "User registered successfully"))` (or via `ApiResponse.<AuthResponse>builder()`).
   - Emits `201 Created` with standard `ApiResponse` envelope.

2. **`login(@Valid @RequestBody LoginRequest request)`**:
   - Accepts validated credentials JSON.
   - Delegates to `authService.login(request)`.
   - Returns `ResponseEntity.ok(ApiResponse.success(response, "Authentication successful"))` (or via `ApiResponse.<AuthResponse>builder()`).
   - Emits `200 OK`.

3. **`getCurrentUser(Authentication authentication)`**:
   - Automatically injected by Spring MVC from the `SecurityContext` (populated by `JwtAuthenticationFilter`).
   - Retrieves the authenticated username via `authentication.getName()`.
   - Calls `authService.getCurrentUserProfile(username)`.
   - Returns `ResponseEntity.ok(ApiResponse.success(profile, "Current user profile retrieved successfully"))`.
   - Emits `200 OK`.

---

# Phase 5: Core File Vault & Deduplication Engine

## 💡 Core Concept: Content-Addressable Storage (CAS) & Physical vs. Logical Files

### 1. The Real-World Analogy: The University Library vs. Buying 1,000 Copies of the Same Textbook

Imagine a university with 1,000 engineering students:
- Every student needs to read the exact same 500-page physics textbook.
- **The Wasteful Way (Traditional Cloud Storage without Deduplication)**:
  Every student buys their own physical paper copy and stores it in their personal locker. 1,000 identical physical books take up 1,000 lockers. If the book is 10 MB, the university wastes 10 GB of space storing 1,000 identical copies!
- **The Smart Way: Content-Addressable Storage (CAS)**:
  The university prints **ONE physical master copy** and places it in the central vault. 
  Each student receives a lightweight **Library Bookmark Card**:
  - Alice's bookmark says: *"My Physics Book -> Points to Master Copy #A7F9..."*
  - Bob's bookmark says: *"Bob's Lab Manual -> Points to Master Copy #A7F9..."*
  - Charlie's bookmark says: *"Physics 101 Notes -> Points to Master Copy #A7F9..."*
- Result:
  - 1,000 students have their own personal file names, tags, and permissions (`user_files` table).
  - But only **ONE physical blob of bytes** exists on the hard drive (`file_contents` table).
  - Space saved: **99.9%**!

---

### 2. Physical File (`FileContent`) vs. Logical File (`UserFile`)

In our Content-Addressable Storage architecture, we strictly separate **Physical Bytes** from **Logical Ownership**:

```text
┌────────────────────────────────────────────────────────────────────────┐
│                        PHYSICAL VS LOGICAL SEPARATION                  │
├────────────────────────────────────────┬───────────────────────────────┤
│ Physical Entity: FileContent           │ Logical Entity: UserFile      │
├────────────────────────────────────────┼───────────────────────────────┤
│ Mapped to: `file_contents` table       │ Mapped to: `user_files` table │
│ Represents the RAW BYTES on disk.      │ Represents USER OWNERSHIP.    │
│ Key: SHA-256 Hash of file contents.    │ Key: User's filename & folder.│
│ Has NO filename (bytes have no name!). │ Has user's filename ("doc.pdf")│
│ Has NO owner (anyone can have bytes).  │ Has owner (`user_id`).        │
│ Has `reference_count`: how many users  │ Points to `FileContent` via   │
│ point to this identical blob.          │ foreign key.                  │
└────────────────────────────────────────┴───────────────────────────────┘
```

---

### 3. How Reference Counting Works During Upload & Deletion

```text
[Alice uploads "notes.pdf" (SHA-256: 4f8a...)]
  │
  ├─ 1. Compute SHA-256 hash: "4f8a..."
  ├─ 2. Does "4f8a..." exist in `file_contents`? NO.
  ├─ 3. Save bytes to disk: `/storage/4f/8a/4f8a...blob`
  └─ 4. Insert into `file_contents`: { hash: "4f8a...", reference_count: 1 }

[Bob uploads "homework.pdf" (Identical bytes! SHA-256: 4f8a...)]
  │
  ├─ 1. Compute SHA-256 hash: "4f8a..."
  ├─ 2. Does "4f8a..." exist in `file_contents`? YES!
  ├─ 3. DO NOT SAVE BYTES TO DISK (Zero disk written! Instant upload!)
  ├─ 4. Increment `file_contents`: reference_count = 2
  └─ 5. Insert into `user_files`: { name: "homework.pdf", content_id: "..." }

[Alice deletes "notes.pdf"]
  │
  ├─ 1. Delete Alice's `user_files` row.
  ├─ 2. Decrement `file_contents`: reference_count: 2 -> 1.
  └─ 3. reference_count > 0? YES. KEEP physical file on disk (Bob still needs it!).

[Bob deletes "homework.pdf"]
  │
  ├─ 1. Delete Bob's `user_files` row.
  ├─ 2. Decrement `file_contents`: reference_count: 1 -> 0.
  └─ 3. reference_count == 0? YES! Safely delete the physical file from disk.
```

---

## 📁 File 34: `filevault/src/main/java/com/filevault/modules/file/entity/FileContent.java`

### What is this file?
The JPA entity mapping the `file_contents` table. Represents an immutable physical file blob stored on disk, identified uniquely by its SHA-256 hash, and tracked by its active reference count.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Entity`: Marks this class as a persistent Jakarta Persistence entity.
- `@Table(name = "file_contents")`: Maps to the `file_contents` table defined in `V1__initial_schema.sql`.
- `@Getter`, `@Setter`: Generates getters and setters for all fields.
- `@NoArgsConstructor`, `@AllArgsConstructor`, `@Builder`: Lombok constructors and Builder pattern.

#### Fields:
- `id`: Random UUID primary key (`GenerationType.UUID`).
- `sha256Hash`: The 64-character hexadecimal SHA-256 checksum of the file bytes. Unique constraint prevents duplicate rows.
- `fileSizeBytes`: Size of the physical file in bytes (`CHECK (file_size_bytes >= 0)`).
- `storagePath`: Absolute or relative path on disk where the physical blob resides.
- `referenceCount`: Integer count of how many user files reference this physical blob. Initialized to 1.
- `createdAt`: Immutable audit timestamp (`@CreationTimestamp`).

#### Helper Methods:
- `incrementRefCount()`: Increases `referenceCount` by 1 when another user uploads an identical file.
- `decrementRefCount()`: Decreases `referenceCount` by 1 when a user deletes their reference.

---

## 💡 Core Concept: File Visibility & Access Control Models (`FileVisibility`)

### 1. The Real-World Analogy: Security Clearance Badges

Imagine storing a folder of documents inside an office:
1. **`PRIVATE` (Default - Personal Lockbox)**:
   - Stored in your personal locked desk drawer.
   - Only YOU (the owner) have the physical key to open and read it.
   - No other user in the company can see it, search for it, or download it.
2. **`PUBLIC` (The Public Bulletin Board)**:
   - The file is assigned a cryptographic public download link.
   - Anyone on the internet with the link can view or download the file without logging in or having an account.
3. **`SHARED` (The Team Project Room)**:
   - Shared explicitly with specific colleagues via the `file_shares` database table.
   - Each colleague can have granular permissions: `READ` (view only) or `READ_WRITE` (can rename or replace).

---

### 2. Why Use an Enum Instead of Raw Strings?

```text
┌────────────────────────────────────────────────────────────────────────┐
│                        STRING VS ENUM FOR ACCESS CONTROL               │
├────────────────────────────┬───────────────────────────────────────────┤
│ Raw String Approach        │ Type-Safe Java Enum                       │
├────────────────────────────┼───────────────────────────────────────────┤
│ String visibility = "PRVAT"│ FileVisibility.PRIVATE                    │
│ Compiles cleanly!          │ Compile-time safety: compiler rejects any │
│ Breaks at runtime in DB.   │ value not in the enum constants.          │
├────────────────────────────┼───────────────────────────────────────────┤
│ Vulnerable to typo-based   │ Guarantees exact match with PostgreSQL    │
│ security privilege bugs.   │ CHECK (visibility IN ('PRIVATE', ...))    │
└────────────────────────────┴───────────────────────────────────────────┘
```

---

## 📁 File 35: `filevault/src/main/java/com/filevault/modules/file/entity/FileVisibility.java`

### What is this file?
A Java enumeration defining the three supported visibility and access-control scopes for user files.

### Line-by-Line Breakdown:

#### Enum Constants:
- `PRIVATE`: File is accessible only by the creator/owner. This is the default state for newly uploaded files.
- `PUBLIC`: File is accessible to anyone possessing an active public download token link.
- `SHARED`: File has been explicitly shared with other specific registered users.

---

## 💡 Core Concept: Hierarchical Tree Structures in SQL Databases (`Folder`)

### 1. The Real-World Analogy: Folders Inside Folders on Your Desktop

Think of how your laptop computer organizes files:
```text
[User: Alice]
  └── 📁 Documents (Root folder: parent = null)
        └── 📁 Tax Receipts (Child folder: parent = "Documents")
              └── 📁 2026 (Grandchild folder: parent = "Tax Receipts")
```
- In memory, this is a **Tree structure**.
- How do you store a tree structure inside a flat, 2D SQL database table?
- We use an **Adjacency List Model (Self-Referencing Foreign Key)**:
  - Every row in the `folders` table has a `parent_id` column.
  - The `parent_id` column points back to the `id` of another row in the **exact same `folders` table**!
  - If `parent_id IS NULL`, this folder is at the top-level **Root** directory.
  - If `parent_id` has a UUID, this folder is a **Subfolder** inside that parent.

---

### 2. Multi-Column Unique Constraint: `uq_folders_user_parent_name`

In `V1__initial_schema.sql`, we defined:
```sql
CONSTRAINT uq_folders_user_parent_name UNIQUE NULLS NOT DISTINCT (user_id, parent_id, name)
```
Why is this constraint essential?
- You cannot create two folders named `"Photos"` inside the exact same directory for the same user!
- However, Alice can have a `"Photos"` folder in Root, and Bob can also have a `"Photos"` folder in Root (because `user_id` is different).
- Alice can also have `"Photos"` inside `/Work/Photos` and `/Personal/Photos` (because `parent_id` is different).

---

### 3. JPA Relationships: `@ManyToOne` and `FetchType.LAZY`

In `Folder.java`:
```java
@ManyToOne(fetch = FetchType.LAZY)
@JoinColumn(name = "user_id", nullable = false)
private User user;

@ManyToOne(fetch = FetchType.LAZY)
@JoinColumn(name = "parent_id")
private Folder parent;
```

#### Why `FetchType.LAZY`?
- **`EAGER` (Bad for Performance)**: Every time you query a folder, Hibernate automatically runs a SQL JOIN to load the user, and runs another query to load the parent folder, and another to load the grandparent! A simple query ends up loading half the database into RAM!
- **`LAZY` (Production Best Practice)**: Hibernate only loads the folder row. It only fetches the `User` or `parent` if your code explicitly calls `folder.getUser()` or `folder.getParent()`.

---

## 📁 File 36: `filevault/src/main/java/com/filevault/modules/file/entity/Folder.java`

### What is this file?
The JPA entity mapping the `folders` database table. Represents hierarchical user directories, supporting nested subfolders via a self-referencing adjacency list.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Entity`: Marks this class as a Jakarta Persistence entity.
- `@Table(name = "folders", uniqueConstraints = ...)`: Maps to `folders` table and documents the composite unique constraint on `(user_id, parent_id, name)`.
- `@Getter`, `@Setter`: Generates getters and setters for all fields.
- `@NoArgsConstructor`, `@AllArgsConstructor`, `@Builder`: Boilerplate constructors and Builder pattern.

#### Fields:
- `id`: Random UUID primary key (`GenerationType.UUID`).
- `user`: `@ManyToOne(fetch = FetchType.LAZY)` linking this directory to its owning `User`. Foreign key `user_id` with `ON DELETE CASCADE`.
- `name`: Name of the directory (max 255 characters).
- `parent`: Self-referencing `@ManyToOne(fetch = FetchType.LAZY)` pointing to the parent `Folder`. Nullable for root-level folders.
- `createdAt`: Immutable audit timestamp (`@CreationTimestamp`).
- `updatedAt`: Automatic update timestamp (`@UpdateTimestamp`).

#### Helper Method:
- `isRoot()`: Returns `parent == null`. Convenient for business logic to know if a folder is at the root level.

---

## 💡 Core Concept: Logical File Metadata vs. Physical Content (`UserFile`)

### 1. The Real-World Analogy: The Desktop Shortcut / Symbolic Link

Think of a desktop shortcut on your computer:
- The shortcut icon on your desktop is named `"My Important Notes.pdf"`.
- It sits inside your `"Personal"` folder.
- But the shortcut icon **does not contain any file bytes**! It is merely a lightweight pointer pointing to the actual binary file on your disk.
- In our Content-Addressable Storage architecture:
  - **`FileContent`** = The physical bytes on the hard drive (identified by SHA-256 hash).
  - **`UserFile`** = The desktop shortcut! It belongs to a specific user (`user_id`), has a human-readable name (`"resume.pdf"`), resides inside a folder (`folder_id`), has access permissions (`visibility`), and points to the physical blob (`content_id`).

---

### 2. Why We Store Dual MIME Types: `declaredMimeType` vs. `actualMimeType`

In `UserFile.java`, there are two distinct MIME type fields:
```java
private String declaredMimeType; // What the user/browser claimed it was
private String actualMimeType;   // What Apache Tika verified via magic bytes
```

#### Why is this a critical enterprise security feature?
- An attacker can take a dangerous executable file (`virus.exe`), rename it to `"cute_cat.jpg"`, and upload it.
- The web browser only looks at the `.jpg` extension and sends:
  `Content-Type: image/jpeg` (This is the `declaredMimeType`).
- If our backend blindly trusted the browser, we would store and serve a malicious executable disguised as an image!
- In Step 15, we built **`MimeTypeDetector`** (powered by Apache Tika), which inspects the file's raw binary magic bytes:
  - Apache Tika inspects the header: `4D 5A` (Windows Portable Executable).
  - Tika detects: `application/x-msdownload` (This is the `actualMimeType`).
- By storing both:
  1. We never get tricked by extension-spoofing attacks.
  2. We can detect discrepancies and flag suspicious uploads.
  3. We always serve the file back with its verified, safe MIME type.

---

### 3. Database Foreign Key Deletion Behaviors (Cascades)

Look at the three foreign keys in `user_files`:
1. `user_id REFERENCES users(id) ON DELETE CASCADE`:
   - If a user deletes their entire account, all their logical file records are automatically wiped out.
2. `content_id REFERENCES file_contents(id) ON DELETE RESTRICT`:
   - Prevents accidental deletion of physical file blobs while user files still reference them!
3. `folder_id REFERENCES folders(id) ON DELETE SET NULL`:
   - If a user deletes a folder, the files inside are not lost—their `folder_id` becomes `null`, moving them safely to the Root directory!

---

## 📁 File 37: `filevault/src/main/java/com/filevault/modules/file/entity/UserFile.java`

### What is this file?
The JPA entity mapping the `user_files` table. Represents the user-facing logical file record in the vault, linking the owning `User`, the directory `Folder`, the physical `FileContent`, and security `FileVisibility`.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Entity`: Jakarta Persistence entity.
- `@Table(name = "user_files")`: Maps to the `user_files` relational table.
- `@Getter`, `@Setter`: Lombok accessors.
- `@NoArgsConstructor`, `@AllArgsConstructor`, `@Builder`: Lombok constructors and Builder pattern.

#### Fields:
- `id`: Random UUID primary key (`GenerationType.UUID`).
- `user`: `@ManyToOne(fetch = FetchType.LAZY)` linking the file to the owner `User`.
- `content`: `@ManyToOne(fetch = FetchType.LAZY)` pointing to the physical `FileContent` blob.
- `folder`: `@ManyToOne(fetch = FetchType.LAZY)` pointing to the enclosing `Folder` (nullable for root files).
- `filename`: Original name of the file uploaded by the user (max 255 chars).
- `declaredMimeType`: MIME type reported by the HTTP client header.
- `actualMimeType`: Cryptographically verified MIME type detected via Apache Tika magic-byte inspection.
- `fileSizeBytes`: Size of the file in bytes.
- `visibility`: `@Enumerated(EnumType.STRING)` access control scope (`PRIVATE`, `PUBLIC`, `SHARED`). Defaults to `PRIVATE`.
- `downloadCount`: Total number of times this file has been downloaded. Defaults to 0.
- `createdAt`: Immutable creation timestamp (`@CreationTimestamp`).
- `updatedAt`: Modification timestamp (`@UpdateTimestamp`).

#### Helper Methods:
- `incrementDownloadCount()`: Atomically increases `downloadCount` by 1.

---

## 💡 Core Concept: Content-Addressable Queries & Aggregations (`FileContentRepository`)

### 1. How `findBySha256Hash` Powers Instant Deduplication

When a user uploads a 50 MB video:
1. `HashUtils.calculateSha256(inputStream)` streams the file and computes its 64-character hash:
   `"e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"`
2. The service calls:
   `fileContentRepository.findBySha256Hash(hash)`
3. **If present (Duplicate Found!)**:
   - Zero bytes written to disk!
   - We reuse the existing `FileContent` entity and increment its `referenceCount`.
   - The user experiences an **instant 0-millisecond upload**, and the system saves 50 MB of hard disk space!
4. **If empty (New Unique Content)**:
   - We write the binary bytes to disk.
   - We create a new `FileContent` row with `referenceCount = 1`.

---

### 2. What is `COALESCE` in JPQL Queries?

In `FileContentRepository`, we write:
```java
@Query("SELECT COALESCE(SUM(fc.fileSizeBytes), 0L) FROM FileContent fc")
Long getTotalPhysicalStorageBytes();
```

#### Why is `COALESCE` mandatory?
- In standard SQL / JPQL, if the `file_contents` table is **empty** (e.g., brand-new installation), `SUM(fileSizeBytes)` evaluates to **`NULL`**, not `0`!
- If Java tries to assign SQL `NULL` to an unboxed calculation, or if an endpoint expects a number, `null` can cause unexpected `NullPointerException`s.
- `COALESCE(SUM(...), 0L)` tells the database:
  *"If the sum is null (no rows exist), return 0L instead of null!"*

---

## 📁 File 38: `filevault/src/main/java/com/filevault/modules/file/repository/FileContentRepository.java`

### What is this file?
The Spring Data JPA repository for the `FileContent` entity. Provides derived database lookup methods by cryptographic SHA-256 hash and system-wide storage aggregation queries.

### Line-by-Line Breakdown:

#### Interface Declaration:
- `public interface FileContentRepository extends JpaRepository<FileContent, UUID>`:
  - Extends Spring Data's `JpaRepository`, inheriting standard CRUD methods (`save`, `findById`, `delete`, `count`).
  - Managed entity: `FileContent`, Primary Key: `UUID`.
- `@Repository`: Marks this interface as a Spring Data repository component.

#### Query Methods:

1. **`Optional<FileContent> findBySha256Hash(String sha256Hash)`**:
   - Queries PostgreSQL using the unique index `idx_file_contents_hash`.
   - Returns an `Optional<FileContent>`: empty if the file is new, populated if identical content already exists.

2. **`boolean existsBySha256Hash(String sha256Hash)`**:
   - Fast existence check generating `SELECT 1 FROM file_contents WHERE sha256_hash = ? LIMIT 1`.

3. **`List<FileContent> findByReferenceCount(Integer referenceCount)`**:
   - Finds physical content records with a specific reference count (e.g. `referenceCount = 0` for disk garbage collection).

4. **`Long getTotalPhysicalStorageBytes()`**:
   - Uses `@Query` with `COALESCE(SUM(fc.fileSizeBytes), 0L)` to calculate the total physical disk space consumed across the entire vault.

---

> 📌 *Note: This document has concluded. Project documentation and step-by-step breakdowns continue in the active notes file: [NOTES_4.md](file:///home/rzn/Projects/filevault_java/NOTES_4.md).*








