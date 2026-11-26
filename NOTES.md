# Spring Boot Through Building: Beginner's Comprehensive Project Guide

> ⚠️ **CRITICAL AGENT OPERATING DIRECTIVE**:
> - **DO NOT WRITE/CREATE/EDIT APPLICATION CODE FILES IN THE WORKSPACE.**
> - All application code, configuration snippets, SQL, and commands **MUST BE PROVIDED IN THE CHAT WINDOW ONLY** for manual review and insertion by the user.
> - The agent is strictly permitted to edit **ONLY** these 5 tracking/documentation files:
>   `ERROR_TRACKER.md`, `NOTES.md`, `PRODUCTION_SETUP_GUIDE.md`, `PROGRESS_TRACKER.md`, and `PROJECT_BLUEPRINT_AND_CONCEPTS.md`.
> - Do not run execution/build commands autonomously.

Welcome! If you are learning Spring Boot for the first time directly by building this production project, this document is your personal learning manual. Every file we create is explained here in plain, beginner-friendly terms with real-world analogies.

---

## 🧠 Part 0: The Big Picture — How Spring Boot Works

Before looking at individual files, here is the mental model of a Spring Boot backend:

```text
[ Client (Browser / Postman / React) ]
               │
               ▼ (HTTP Request: e.g., POST /api/v1/files)
┌─────────────────────────────────────────────────────────────┐
│                      SPRING BOOT BACKEND                    │
│                                                             │
│  1. Security & Filters   (Checks: Is JWT token valid?       │
│                           Rate limit < 2 calls/sec?)        │
│          │                                                  │
│          ▼                                                  │
│  2. Controller           (Traffic Police: Validates input,  │
│                           routes request to Service)        │
│          │                                                  │
│          ▼                                                  │
│  3. Service Layer        (The Brain: Has business logic,    │
│                           calculates SHA-256 hash,          │
│                           checks quota, deduplicates)       │
│          │                                                  │
│          ▼                                                  │
│  4. Repository Layer     (Data Access: Talks to PostgreSQL  │
│                           using Spring Data JPA / Hibernate)│
│          │                                                  │
│          ▼                                                  │
│  5. Database             (PostgreSQL: Stores metadata)      │
│  6. Disk Storage         (Local Folder: Stores actual files)│
└─────────────────────────────────────────────────────────────┘
```

---

## 🗄️ Part 0.1: Storage Architecture — Local Storage vs. MinIO / S3

### 1. What is Local Storage?
* **How it works**: Your Java program writes files directly to a folder on your computer's hard drive (e.g., `./storage/{sha256_hash}`) using standard Java filesystem commands (`Files.copy()`, `FileOutputStream`).
* **Pros**: Extremely fast, simple, zero external network calls, zero extra software to run.
* **The Big Flaw in Production (Horizontal Scaling)**:
  * In production, applications run across multiple servers behind a load balancer (Server 1, Server 2, Server 3).
  * If a user uploads `document.pdf` and the request hits **Server 1**, it gets saved to Server 1's local hard drive.
  * If that user (or another user) tries to download the file later and the load balancer routes the request to **Server 2**, Server 2 checks its own local hard drive and throws a **404 Not Found** error!

### 2. What is MinIO and how does it relate to Local Storage?
* **MinIO is an open-source Object Storage server**:
  * It speaks the exact same HTTP REST API as **Amazon S3** (`PutObject`, `GetObject`, `DeleteObject`).
  * Behind the scenes, MinIO *also* stores files on disk, but it acts as a **central network hub** accessible by all backend servers over HTTP.
  * **Why developers use MinIO**: In real production, companies use cloud storage like AWS S3 or Google Cloud Storage. But AWS costs money and requires an internet connection. MinIO runs locally in Docker so you can write and test "S3-compatible" code on your laptop for free.

### 3. What are we using in this project in place of MinIO?
In this project, we use the **Storage Abstraction Pattern (Dependency Inversion Principle)**:

We will define a clean Java interface:
```java
public interface StorageService {
    void store(String contentHash, InputStream data, long sizeBytes);
    Resource loadAsResource(String contentHash);
    void delete(String contentHash);
    boolean exists(String contentHash);
}
```

* **For Development (`LocalStorageServiceImpl`)**:
  * We implement this interface to write directly to `./storage/`.
  * **Benefit**: Keeps our development lightweight and fast. You don't need an extra MinIO container running, S3 buckets, access keys, or complicated S3 connection settings.
* **For Production in the Future (`S3StorageServiceImpl` / `MinioStorageServiceImpl`)**:
  * Because the file vault only interacts with `StorageService`, you can swap to MinIO or AWS S3 later **without touching a single line of your upload, deduplication, or database code!**

---

## 📁 File 1: `filevault/pom.xml` (The Project Blueprint)

### What is this file?
`pom.xml` stands for **Project Object Model**. It is the heart of Apache Maven (Java's package manager, similar to `package.json` in Node.js or `requirements.txt` in Python).

### Why do we need it?
In Java, you don't download `.jar` files manually from the internet. You declare what libraries you want in `pom.xml`, and Maven automatically downloads them, verifies their integrity, checks compatibility, and compiles your code.

### Beginner Breakdown of Dependencies in our `pom.xml`:

| Dependency | Plain English Explanation | Why We Need It in FileVault |
| :--- | :--- | :--- |
| **`spring-boot-starter-parent`** | The "Master Recipe". It locks in pre-tested, compatible versions for all Spring libraries so they don't crash into each other. | Eliminates dependency conflicts. |
| **`spring-boot-starter-webmvc`** | Gives you an embedded web server (Apache Tomcat) and REST Controller support (`@RestController`, `@GetMapping`, `@PostMapping`). | Allows our app to listen on port 8080 and accept HTTP requests. |
| **`spring-boot-starter-data-jpa`** | Java Persistence API with Hibernate. Translates Java objects into SQL queries automatically. | Lets us write `userRepository.save(user)` instead of writing raw `INSERT INTO users...` SQL. |
| **`spring-boot-starter-security`** | The bouncer of the application. Intercepts every incoming HTTP request and checks authentication. | Protects private files, enforces login passwords (with BCrypt hashing), and handles roles (User vs Admin). |
| **`spring-boot-starter-validation`** | Request validation using annotations like `@NotBlank`, `@Size`, `@Email`. | Prevents bad data from reaching our database (e.g., rejecting an empty username before processing). |
| **`postgresql`** | The JDBC database driver. The low-level translator between Java and the PostgreSQL database engine. | Allows Java to send TCP packets to PostgreSQL on port 5432. |
| **`spring-boot-starter-flyway`** | Database version control tool. Runs SQL migration scripts sequentially (`V1`, `V2`, etc.) when the app starts. | Ensures the database schema is created identically on every machine without manual SQL execution. |
| **`spring-boot-starter-actuator`** | Production monitoring tool. Exposes health check endpoints like `/actuator/health`. | Lets monitoring tools know if the app and database are healthy or down. |
| **`lombok`** | A compile-time helper tool. Automatically writes getters, setters, constructors, and `toString()` methods behind the scenes using annotations like `@Getter`, `@Setter`, `@Builder`. | Keeps Java code clean and eliminates hundreds of lines of boilerplate. |
| **`tika-core`** (Apache Tika) | Magic-byte file inspector. Reads the first few hexadecimal bytes of a file to detect its real format. | Prevents attacks where a user renames `malicious.exe` to `photo.png`. |
| **`bucket4j-core`** | Token Bucket rate limiter library. | Enforces our project rule: maximum 2 API calls per second per user. |
| **`jjwt` (Java JWT)** | JSON Web Token library. Creates cryptographically signed tokens when users log in. | Stateless authentication. The client sends `Bearer <token>` on every request. |
| **`springdoc-openapi`** | Swagger UI generator. Scans your Java controllers and generates interactive web documentation. | Lets you test all API endpoints in your browser at `/swagger-ui.html`. |

### What is `./mvnw` vs `mvn`?
* `mvn` is the global Maven command installed on your OS.
* `mvnw` is the **Maven Wrapper** script located inside `filevault/`. It ensures that anyone who downloads this project uses the exact same Maven version, even if they don't have Maven installed globally.

---

## 📁 File 2: `docker-compose.yml` (The Local Database Engine)

### What is this file?
Docker Compose is an infrastructure configuration file. It tells Docker to spin up services (in our case, PostgreSQL 16) in an isolated container.

### Why do we need it?
* **Zero host pollution**: You don't have to install PostgreSQL directly on your computer or worry about conflicting versions.
* **Persistent storage**: The `postgres_data` volume ensures that your database rows (users, file records) are saved safely to disk and don't disappear when the container is stopped.
* **Healthcheck**: Uses `pg_isready` to constantly verify that PostgreSQL is ready to accept connections.

---

## 📁 File 3: `filevault/src/main/resources/application.yaml` (The App Control Panel)

### What is this file?
`application.yaml` is the master configuration file for Spring Boot. When your app launches, Spring reads this file first to configure every bean, database connection, and security key.

### Plain English Breakdown of Each Section:

1. **`server.port: 8080`**:
   - The HTTP port where our Spring Boot backend listens for incoming requests.
2. **`spring.datasource`**:
   - Tells Spring how to connect to PostgreSQL:
     - `url`: `jdbc:postgresql://localhost:5432/filevault_db`
     - `username`: `vault_user`
     - `password`: `vault_secret_password`
   - **HikariCP**: The connection pool. Opening a database connection takes ~50ms. Hikari maintains a pool of 10 ready-to-use connections so requests can query instantly without waiting.
3. **`spring.jpa.hibernate.ddl-auto: validate`**:
   - **Production Rule**: In beginner tutorials, people use `ddl-auto: update`, which lets Hibernate change tables on the fly. In production, this can accidentally delete columns or wipe data.
   - `validate` tells Hibernate: *"Do NOT alter my database. Flyway will build the tables. You just check that my Java classes match what Flyway built."*
4. **`spring.jpa.open-in-view: false` (Critical Best Practice)**:
   - By default, Spring Boot keeps database connections open until the entire HTTP response is sent back to the browser.
   - If a client has a slow internet connection, your database connection is held hostage.
   - Setting this to `false` ensures database transactions close immediately after the Service layer finishes its work.
5. **`spring.servlet.multipart`**:
   - `max-file-size: 50MB`: Maximum size of a single uploaded file.
   - `max-request-size: 200MB`: Maximum size if uploading multiple files in one batch.
   - Prevents users from crashing the server's memory with gigabyte-sized files.
6. **`filevault.*` (Our Custom Domain Properties)**:
   - These are our own custom application variables:
     - `filevault.storage.upload-dir`: Where deduplicated file blobs are written on disk (`./storage`).
     - `filevault.quota.default-user-quota-bytes`: The 10 MB default quota per user required by the spec.
     - `filevault.rate-limit`: The 2 calls per second limit.
     - `filevault.jwt.secret`: The secret cryptographic key used to sign and verify login tokens.

---

## 💡 The Core Architectural Question: If We Use JPA (an ORM), Why Write SQL?

This is one of the most important concepts separating **hobby projects** from **production enterprise systems**.

### 1. What does JPA actually do?
JPA (Java Persistence API), powered by Hibernate, is an **ORM (Object-Relational Mapper)**.
Its primary job is **DML (Data Manipulation Language)** at runtime:
- You write: `userRepository.save(new User(...))`
- JPA generates behind the scenes: `INSERT INTO users (id, username, ...) VALUES (...)`
- You write: `userRepository.findByEmail("test@example.com")`
- JPA generates: `SELECT * FROM users WHERE email = ?`

JPA saves you from writing repetitive CRUD queries and mapping database rows into Java objects by hand.

### 2. Why don't we let JPA create our database tables?
In beginner tutorials, people often configure:
```yaml
spring.jpa.hibernate.ddl-auto: update # ⚠️ DANGEROUS IN PRODUCTION
```
With `update`, Hibernate scans your Java classes and automatically creates or alters tables. **In real-world production companies, this is strictly forbidden.** Here is why:

| Risk / Limitation | What Happens with Hibernate `ddl-auto: update` | How Flyway + Handcrafted SQL Solves It |
| :--- | :--- | :--- |
| **Accidental Data Loss** | If you rename a field in Java (`username` -> `userHandle`), Hibernate **drops the old column** (deleting all existing user data!) and creates a blank new column. | Flyway migrations are immutable scripts (`V1`, `V2`). Schema changes are explicit, reviewed, and never delete data silently. |
| **Multi-Developer & CI/CD Sync** | If 3 developers add different columns to entities on different Git branches, Hibernate's schema auto-generation becomes unpredictable and desynchronized. | Flyway tracks version numbers in a table called `flyway_schema_history`. Every environment applies the exact same migration scripts in the exact same order. |
| **Fine-Tuned Database Features** | Hibernate cannot reliably generate advanced PostgreSQL features: composite indexes, partial indexes, check constraints (`CHECK (reference_count >= 0)`), or specific foreign key actions (`ON DELETE RESTRICT`). | You have 100% full control over PostgreSQL's native capabilities, performance indexes, and data integrity constraints. |
| **Zero Downtime Deployments** | Hibernate alters tables immediately when the app boots, potentially locking active tables during peak production traffic. | Migration scripts can be tested, staged, and executed with precise maintenance control. |

### 3. The Production Division of Responsibility: Flyway + JPA

In modern engineering:
- **Flyway owns the DDL (Data Definition Language)**: Creating, altering, and indexing tables via versioned SQL scripts (`V1__...sql`, `V2__...sql`). Think of Flyway as **"Git for your Database Schema"**.
- **JPA owns the DML (Data Manipulation Language)**: Reading, inserting, updating, and deleting rows in Java at runtime.
- **The Bridge (`ddl-auto: validate`)**:
  In `application.yaml`, we set `spring.jpa.hibernate.ddl-auto: validate`. This tells Hibernate:
  > *"Do NOT touch or alter the database. Flyway built it. You just check that my Java `@Entity` classes match what Flyway built. If there is a mismatch, fail to boot and alert the developer immediately."*

---

## 📁 File 4: `filevault/src/main/resources/db/migration/V1__initial_schema.sql` (The Database Blueprint)

### What is this file?
This is Flyway's version 1 migration script. When Spring Boot boots up for the first time, Flyway automatically checks the database, sees that version 1 has not been executed yet, and runs this entire script inside a single atomic database transaction.

### Plain English Breakdown of Each Table & Architectural Concept:

#### 1. `CREATE EXTENSION IF NOT EXISTS "pgcrypto";`
- Loads PostgreSQL's cryptographic extension so we can use `gen_random_uuid()` to generate cryptographically random UUID primary keys.

#### 2. `users` Table
- **Why UUID instead of auto-incrementing numbers (1, 2, 3...)?**
  If IDs were numbers, an attacker could iterate: `/api/v1/users/1`, `/api/v1/users/2` to scrape all profiles. UUIDs (`c9b1...`) are 128-bit unguessable tokens.
- **`storage_quota_bytes` (Default 10 MB = 10,485,760 bytes)**:
  Enforces the project specification: each user gets a fixed 10 MB quota.
- **`used_storage_bytes`**:
  Tracks total bytes currently consumed by the user's files.
- **`CHECK (used_storage_bytes >= 0)`**:
  A database constraint guaranteeing used storage can never become negative due to a software bug.

#### 3. `folders` Table
- Hierarchical folders created by users.
- **`parent_id UUID REFERENCES folders(id) ON DELETE CASCADE`**:
  A self-referencing relationship (a folder can live inside another folder). If a parent folder is deleted, all subfolders inside it are automatically deleted (`CASCADE`).
- **`UNIQUE NULLS NOT DISTINCT (user_id, parent_id, name)`**:
  Prevents a user from creating two folders with the exact same name in the same parent directory.

#### 4. `file_contents` Table (The Physical CAS Layer)
This is the heart of the Content-Addressable Storage (CAS) engine.
- **`sha256_hash VARCHAR(64) NOT NULL UNIQUE`**:
  The SHA-256 fingerprint of the file's raw bytes (64 hexadecimal characters).
- **`reference_count INT NOT NULL DEFAULT 1`**:
  Tracks how many users currently own this identical file.
  - If 5 users upload the exact same `employee_handbook.pdf`:
    - Only **ONE** row exists in `file_contents`.
    - Only **ONE** physical file exists on disk.
    - `reference_count = 5`.
- **`CHECK (reference_count >= 0)`**:
  Prevents reference count underflow.

#### 5. `user_files` Table (The Logical File Layer)
What the user sees in their personal dashboard.
- Points to `content_id` in `file_contents`.
- **`ON DELETE RESTRICT` on `content_id`**:
  Crucial safety constraint! You can **never** delete a row from `file_contents` if any `user_files` row is still referencing it.
- **`declared_mime_type` vs `actual_mime_type`**:
  - `declared_mime_type`: What the browser claimed the file was (e.g. from the `.pdf` extension).
  - `actual_mime_type`: What our backend detected by reading the magic bytes with Apache Tika.
  - Comparing these detects malicious masquerading files!
- **`visibility`**: `PRIVATE`, `PUBLIC`, or `SHARED`.
- **`download_count`**: Incremented each time the file is downloaded.

#### 6. `file_shares` Table
- Allows user A to grant user B access to a specific file with permissions (`READ`, `DOWNLOAD`).
- **`UNIQUE (file_id, shared_with_user_id)`**: Prevents duplicate share grants.

#### 7. `file_tags` Table
- Allows tagging files (e.g. "taxes", "legal", "personal") for multi-criteria searching.

#### 8. `audit_logs` Table
- An immutable audit trail for security compliance.
- Records every sensitive action (`UPLOAD`, `DOWNLOAD`, `DELETE`, `SHARE`), along with client IP address and timestamp.
- Note: `file_id` is stored without a foreign key cascade so that even if a user deletes a file, the audit log of that file's history remains intact.

---

## 🚦 Where We Are & What Comes Next

- **Completed**:
  - [x] Step 1: `filevault/pom.xml` (Dependencies & Build)
  - [x] Step 2: `docker-compose.yml` (PostgreSQL 16 running & healthy)
  - [x] Step 3: `filevault/src/main/resources/application.yaml` (Configurations)
  - [x] Step 4: `V1__initial_schema.sql` (Flyway Database Tables)
- **Currently Implementing**:
  - [ ] Step 5: `FilevaultApplication.java` (Spring Boot Entrypoint)
- **Next**:
  - Step 6: `ApiResponse.java` (Standard generic JSON envelope)

---

## 🫘 Core Concept: What Are "Beans" in Spring Boot?

Before we can understand `FilevaultApplication.java`, we must understand the single most important concept in Spring Boot: **Beans**.

### The Problem That Beans Solve

Imagine you're building a restaurant. You have:
- A **Chef** (Service class) that cooks food
- A **Waiter** (Controller class) that takes orders and serves food
- A **Fridge** (Repository class) that stores ingredients

In regular Java, the Waiter would have to **manually build** the Chef and the Fridge every time:

```java
// Without Spring — manual wiring (BAD in large apps)
public class WaiterController {
    public void serveCustomer() {
        Fridge fridge = new Fridge();           // Waiter builds a fridge
        Chef chef = new Chef(fridge);           // Waiter builds a chef and hands it the fridge
        Food food = chef.cook("pasta");         // Finally can serve
    }
}
```

This becomes a nightmare in a real application with 50+ classes. Every class has to know how to build all its dependencies, and if you change the Fridge constructor, you have to update it in 30 places.

### Spring's Solution: The IoC Container (The "Bean Factory")

Spring says: *"Don't build your own objects. I'll build them, store them, and hand them to whoever needs them."*

A **Bean** is simply a Java object that Spring creates, manages, and stores in its internal container (called the **IoC Container** or **ApplicationContext**). Think of it as a warehouse where Spring keeps one instance of every important class.

```java
// With Spring — automatic wiring (GOOD)
@RestController  // Spring: "I'll create this and manage it as a Bean"
public class WaiterController {

    private final Chef chef;  // Spring automatically provides this

    public WaiterController(Chef chef) {  // Spring sees this and injects the Chef bean
        this.chef = chef;
    }

    public void serveCustomer() {
        Food food = chef.cook("pasta");  // Just use it — Spring wired everything
    }
}
```

### How Do You Tell Spring Which Classes Are Beans?

You mark them with special annotations:

| Annotation | Purpose | Example Class |
| :--- | :--- | :--- |
| `@Component` | Generic: "This is a Spring-managed bean." | Any utility class |
| `@Service` | Specialization of @Component for **business logic** classes. | `AuthService`, `FileService` |
| `@Repository` | Specialization of @Component for **database access** classes. | `UserRepository`, `FileContentRepository` |
| `@RestController` | Specialization of @Component for **HTTP endpoint** classes. | `AuthController`, `FileController` |
| `@Configuration` | A class that **defines** how to create other beans. | `SecurityConfig`, `OpenApiConfig` |

All of these annotations tell Spring: *"Create an instance of this class, keep it in your warehouse, and give it to anyone who asks."*

### Dependency Injection (DI): The Delivery System

When Spring creates a bean and sees it needs other beans (via constructor parameters), it automatically **injects** them. This is called **Dependency Injection**.

```text
Spring Boot starts up:
  1. Scans all packages under com.filevault.*
  2. Finds @Repository UserRepository → creates it, stores in container
  3. Finds @Service AuthService → sees it needs UserRepository in constructor
     → fetches UserRepository from container → injects it → stores AuthService
  4. Finds @RestController AuthController → sees it needs AuthService
     → fetches AuthService from container → injects it → stores AuthController
  5. All beans are wired. App is ready to serve HTTP requests.
```

### Bean Lifecycle: Singleton by Default

By default, every bean is a **Singleton** — Spring creates exactly ONE instance and reuses it for every request. This is efficient because:
- You don't waste memory creating new objects per HTTP request.
- Database connection pools (HikariCP) and security filters only need one instance.

---

## 📁 File 5: `filevault/src/main/java/com/filevault/FilevaultApplication.java` (The Ignition Key)

### What is this file?
This is the **entry point** of the entire Spring Boot application. When you run `./mvnw spring-boot:run`, the JVM calls the `main()` method in this class, which triggers the entire Spring Boot startup machinery.

Think of it as turning the ignition key in a car — one small action that starts the engine, dashboard, AC, radio, and everything else.
/**
 * Secure File Vault — Application Entrypoint.
 *
 * <p>This is the main class that bootstraps the entire Spring Boot application.
 * {@code @SpringBootApplication} combines three core annotations:
 * <ul>
 *   <li>{@code @Configuration} — Marks this as a configuration source.</li>
 *   <li>{@code @EnableAutoConfiguration} — Auto-configures beans from classpath dependencies.</li>
 *   <li>{@code @ComponentScan} — Scans {@code com.filevault.*} for Spring-managed components.</li>
 * </ul>
 *
 * <p>{@code @EnableConfigurationProperties} activates type-safe binding of custom
 * {@code filevault.*} properties from {@code application.yaml} to Java configuration classes.
 */
### Line-by-Line Breakdown:

#### `package com.filevault;`
- Declares this class belongs to the root package `com.filevault`.
- **Why this matters**: `@ComponentScan` (hidden inside `@SpringBootApplication`) will scan this package **and every sub-package** underneath it. This means ALL classes in `com.filevault.config`, `com.filevault.security`, `com.filevault.modules.user`, etc. will be automatically discovered.
- **Critical Rule**: Never place this class inside a sub-package (like `com.filevault.config`). If you did, Spring would only scan `com.filevault.config.*` and miss everything else!

#### `@SpringBootApplication`
This single annotation is a shortcut that combines **three** annotations:

| Hidden Annotation | What It Does | Real-World Analogy |
| :--- | :--- | :--- |
| `@Configuration` | Marks this class as a bean definition source. Spring reads it like a recipe book. | *The restaurant owner's recipe book.* |
| `@EnableAutoConfiguration` | Spring Boot reads your `pom.xml` dependencies and `application.yaml`, then auto-configures everything it can. | *You hired a manager (Spring) who sees you bought a PostgreSQL driver and JPA → automatically sets up database connections, Hibernate, connection pools, Flyway — without you writing a single config class.* |
| `@ComponentScan(basePackages = "com.filevault")` | Spring walks through every sub-package under `com.filevault`, finds every class annotated with `@Component`, `@Service`, `@Repository`, `@Controller`, etc., and registers them as beans. | *The factory foreman walks every floor, finds every worker with a badge, and assigns them to their station.* |

#### `@EnableConfigurationProperties`
- This activates the ability to bind custom YAML properties to type-safe Java objects.
- In `application.yaml`, we defined custom properties like `filevault.storage.upload-dir`, `filevault.jwt.secret`, etc.
- Later (Step 17), we'll create a `StorageProperties.java` class with `@ConfigurationProperties(prefix = "filevault")`. That class will automatically read all `filevault.*` values from YAML into Java fields.
- Without `@EnableConfigurationProperties`, Spring Boot ignores `@ConfigurationProperties` classes entirely.
- **Why add it now?** We prepare the infrastructure early so it's ready when we need it. No code will break — it simply has no effect until a `@ConfigurationProperties` class exists.

#### `public static void main(String[] args)`
- Standard Java entry point. The JVM runs this method first.
- `SpringApplication.run(FilevaultApplication.class, args)` does all the heavy lifting:

```text
SpringApplication.run() triggers this sequence:
  ┌─────────────────────────────────────────────────────┐
  │ 1. Create the ApplicationContext (Bean Container)   │
  │ 2. Read application.yaml                            │
  │ 3. Auto-configure from pom.xml dependencies         │
  │ 4. Scan com.filevault.* for @Component classes       │
  │ 5. Create and wire all Beans (Dependency Injection)  │
  │ 6. Run Flyway migrations (V1__initial_schema.sql)    │
  │ 7. Validate Hibernate entities against DB schema     │
  │ 8. Start embedded Tomcat on port 8080                │
  │ 9. Application is ready to handle HTTP requests      │
  └─────────────────────────────────────────────────────┘
```

### Common Beginner Mistakes with This File:
1. **Putting it in a sub-package** (e.g. `com.filevault.app`) → Component scanning misses other packages.
2. **Creating multiple `@SpringBootApplication` classes** → Spring doesn't know which one to use.
3. **Forgetting it exists** → It's small but it's the foundation. Every annotation you add here affects the entire application.

---

## 💡 Core Concept: Why Do APIs Need a Standardized Response Envelope?

### The Problem: Inconsistent API Responses

Imagine you're building a mobile app that talks to your backend. Without a standard response format, every endpoint returns data differently:

```json
// GET /api/v1/files/123 → returns the file directly
{ "filename": "report.pdf", "size": 1024 }

// POST /api/v1/auth/register → returns a message
{ "message": "User created" }

// GET /api/v1/files → returns a raw array
[ { "filename": "a.pdf" }, { "filename": "b.pdf" } ]

// Error? Who knows what shape it is...
{ "error": "Not found" }
// or maybe
{ "status": 404, "msg": "File doesn't exist" }
```

The frontend developer has to write **different parsing logic for every endpoint**. If someone adds a new endpoint with a slightly different format, the app breaks.

### The Solution: A Universal Envelope

Every single response from our API — success or failure — is wrapped in the **exact same JSON structure**:

```json
// Success response:
{
  "success": true,
  "message": "File uploaded successfully",
  "data": {
    "filename": "report.pdf",
    "size": 1024,
    "sha256Hash": "e3b0c44..."
  }
}

// Error response:
{
  "success": false,
  "message": "File not found",
  "data": null
}

// List response:
{
  "success": true,
  "message": "Files retrieved",
  "data": [
    { "filename": "a.pdf" },
    { "filename": "b.pdf" }
  ]
}
```

Now the frontend only needs ONE parsing function:
```javascript
const response = await fetch('/api/v1/files/123');
const json = await response.json();
if (json.success) {
  // Use json.data — always in the same place
} else {
  // Show json.message — always a human-readable error
}
```

### Why This Matters in Production
- **Consistency**: Every consumer of your API (mobile apps, web frontends, third-party integrations) can rely on a predictable format.
- **Debugging**: When something goes wrong, the `message` field always tells you what happened.
- **Extensibility**: If you later add pagination, you can add a `pagination` field inside the envelope without breaking anything.

---

## 📁 File 6: `filevault/src/main/java/com/filevault/common/dto/ApiResponse.java` (The Universal Envelope)

### What is this file?
A **DTO (Data Transfer Object)** that wraps every single API response from our backend into a consistent JSON structure with three fields: `success`, `message`, and `data`.

### What is a DTO?
DTO stands for **Data Transfer Object**. It's a plain Java class whose only purpose is to **carry data between layers** (from Service → Controller → HTTP Response). DTOs have no business logic — they're just containers with fields, getters, and setters.

Think of a DTO as an envelope:
- The **envelope** = the DTO class (`ApiResponse`)
- The **contents inside** = the actual data (`data` field — could be a User, a File, a list, anything)
- The **label on the envelope** = metadata (`success`, `message`)

### Line-by-Line Breakdown:

#### `package com.filevault.common.dto;`
- This class lives inside `common/dto/` because it's a shared utility used by **every controller** in the project (auth, files, shares, admin). It's not specific to any one module.

#### `@Getter` (Lombok)
- Lombok's `@Getter` auto-generates getter methods for all fields at compile time.
- Instead of manually writing `public boolean isSuccess()`, `public String getMessage()`, `public T getData()` — Lombok writes them for you.
- **Why no `@Setter`?** We use the `@Builder` pattern (or `@AllArgsConstructor`) instead. Once an API response is created, it should never be modified. This is called **immutability** — a critical production best practice that prevents accidental data corruption.

#### `@AllArgsConstructor`
- Lombok generates a constructor that accepts ALL fields:
  ```java
  public ApiResponse(boolean success, String message, T data) { ... }
  ```

#### `@Builder`
- Lombok generates a **Builder pattern** — a clean way to create objects with many fields:
  ```java
  // Instead of this (messy, easy to mix up parameter order):
  new ApiResponse(true, "File uploaded", fileData);
  
  // You write this (readable, self-documenting):
  ApiResponse.builder()
      .success(true)
      .message("File uploaded")
      .data(fileData)
      .build();
  ```
- Builders are especially valuable when a class has 5+ fields — you never accidentally swap parameters.

#### `<T>` — Java Generics
- The `<T>` makes `ApiResponse` **generic** — the `data` field can hold ANY type:
  ```java
  ApiResponse<UserProfile>    → data contains a UserProfile object
  ApiResponse<List<FileInfo>> → data contains a list of files
  ApiResponse<Void>           → data is null (e.g., for delete confirmations)
  ```
- Without generics, you'd need separate classes: `UserApiResponse`, `FileApiResponse`, `ListApiResponse`... Generics let ONE class serve all use cases.

#### The `success(data, message)` and `error(message)` Static Factory Methods
- These are **convenience methods** that create responses without using the builder every time:
  ```java
  // In a controller, creating a success response becomes one line:
  return ResponseEntity.ok(ApiResponse.success(userData, "User profile loaded"));
  
  // Creating an error response:
  return ResponseEntity.status(404).body(ApiResponse.error("File not found"));
  ```
- **Static factory methods** are a best practice from *Effective Java* (Joshua Bloch) — they're more readable than constructors and can have descriptive names.

---

## 💡 Core Concept: Why Do We Need a SEPARATE Error Response Class?

### Wait — Doesn't `ApiResponse.error("message")` Already Handle Errors?

Yes, for **simple business errors** (e.g., "File not found", "Quota exceeded"), `ApiResponse.error()` is sufficient. But real-world APIs encounter a much richer category of errors that need **detailed, structured diagnostics**:

```text
What if a user submits a registration form with 5 invalid fields at once?

❌ Bad error response (ApiResponse.error):
{
  "success": false,
  "message": "Validation failed",     ← Which fields? What's wrong?
  "data": null
}

✅ Good error response (ErrorResponse):
{
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/v1/auth/register",
  "timestamp": "2026-11-07T16:00:00Z",
  "validationErrors": {
    "username": "Username must be 3-50 characters",
    "email": "Invalid email format",
    "password": "Password must be at least 8 characters"
  }
}
```

### The Two Response Classes — When to Use Which

| Scenario | Which class? | Why |
| :--- | :--- | :--- |
| **Successful operation** (file uploaded, user logged in) | `ApiResponse.success(data, msg)` | Carries the payload |
| **Simple business error** (file not found, quota exceeded) | `ApiResponse.error(msg)` | Quick one-line error, no field details needed |
| **Validation errors** (bad form input, malformed request) | `ErrorResponse` | Needs field-by-field error map |
| **System errors** (database down, unexpected crash) | `ErrorResponse` | Needs HTTP status code, path, timestamp for debugging |
| **Security errors** (expired JWT, unauthorized access) | `ErrorResponse` | Needs structured details for frontend to react appropriately |

### What is RFC 7807 (Problem Details)?

RFC 7807 is an internet standard that defines a **machine-readable format for HTTP API errors**. It says every error should include:
- **`status`**: The HTTP status code (400, 401, 404, 500, etc.)
- **`error`**: A short human-readable error category ("Bad Request", "Not Found")
- **`message`**: A detailed human-readable explanation
- **`path`**: Which API endpoint triggered the error

Our `ErrorResponse` class follows this standard. This means any frontend, mobile app, or third-party integration can parse our errors in a predictable, standardized way.

---

## 📁 File 7: `filevault/src/main/java/com/filevault/common/dto/ErrorResponse.java` (The Diagnostic Error Envelope)

### What is this file?
A specialized DTO for **error responses** that carries rich diagnostic information: HTTP status code, error category, detailed message, request path, timestamp, and an optional map of field-level validation errors.

### Line-by-Line Breakdown:

#### `@Getter`, `@Builder`, `@AllArgsConstructor` (Lombok)
- Same pattern as `ApiResponse`: auto-generated getters, builder pattern for clean construction, all-args constructor.
- Again, **no `@Setter`** — error responses are immutable once created.

#### `private final int status;`
- The HTTP status code as an integer (e.g., `400`, `401`, `404`, `409`, `429`, `500`).
- We store it as `int` (not as Spring's `HttpStatus` enum) so Jackson can serialize it cleanly to JSON without extra conversion.

#### `private final String error;`
- The short category name that groups this error type (e.g., `"Bad Request"`, `"Not Found"`, `"Conflict"`).
- Maps directly to the standard HTTP reason phrase for the status code.

#### `private final String message;`
- A detailed, human-readable explanation of what went wrong (e.g., `"User with email 'test@test.com' already exists"`).

#### `private final String path;`
- The URI path that triggered the error (e.g., `/api/v1/auth/register`).
- Essential for debugging — in a system with dozens of endpoints, you need to know which one failed.

#### `private final LocalDateTime timestamp;`
- When the error occurred, down to the millisecond.
- Critical for correlating errors with server logs during incident investigation.

#### `private final Map<String, String> validationErrors;`
- An **optional** field (can be `null`).
- When present, contains a map of **field name → error message** pairs for form validation failures.
- Example: `{ "email": "Invalid email format", "password": "Must be at least 8 characters" }`
- This allows frontends to highlight specific form fields in red with their individual error messages.

#### The `of(status, message, path)` Static Factory Method
- A convenience method for creating error responses **without** validation errors (the common case).
- Automatically fills in the `error` field from the status code's reason phrase, sets the timestamp to now, and sets `validationErrors` to `null`.

#### The `ofValidation(message, path, validationErrors)` Static Factory Method
- Specifically for **validation errors** (HTTP 400 Bad Request).
- Pre-sets `status = 400` and `error = "Bad Request"`, and includes the field-level error map.

---

## 💡 Core Concept: Java Exception Hierarchy & Why We Build Custom Exceptions

### How Java Handles Errors: Exceptions

In Java, when something goes wrong, you **throw an exception** — a special object that carries an error message and interrupts normal code flow. Java has a built-in hierarchy:

```text
                    Throwable (root of all errors)
                    /              \
              Exception          Error
             /        \            (JVM crashes — OutOfMemoryError, 
     Checked    RuntimeException    StackOverflowError — you can't fix these)
   (Must be       (Unchecked)
   caught or     
   declared)    
```

| Type | Must Catch? | Example | Used For |
| :--- | :--- | :--- | :--- |
| **Checked Exception** | Yes — compiler forces you to handle it | `IOException`, `SQLException` | External failures (file not found on disk, database connection lost) |
| **RuntimeException (Unchecked)** | No — compiler does NOT force you | `NullPointerException`, `IllegalArgumentException` | Programming bugs or business rule violations |

### Why RuntimeException for Business Exceptions?

In Spring Boot REST APIs, we use **RuntimeException** (unchecked) for all custom business exceptions because:

1. **Clean controller code**: You don't want every controller method cluttered with `try/catch` blocks and `throws` declarations.
2. **Centralized handling**: Spring's `@RestControllerAdvice` (Step 13) catches all RuntimeExceptions in ONE place and converts them to proper HTTP responses.
3. **Industry standard**: Spring Boot itself uses this pattern — `EntityNotFoundException`, `AccessDeniedException` are all unchecked.

### Our Exception Family Tree

We're building a hierarchy of custom exceptions, all extending a single base class `AppException`:

```text
RuntimeException (Java built-in)
  └── AppException (Step 8) — our base class
        ├── ResourceNotFoundException (Step 9)     → HTTP 404
        ├── StorageQuotaExceededException (Step 10) → HTTP 400
        ├── InvalidFileException (Step 11)          → HTTP 400
        └── RateLimitExceededException (Step 12)    → HTTP 429
```

**Why a base class?** Instead of each exception independently extending `RuntimeException`, they all share `AppException`. This gives us:
- A common `HttpStatus` field — every business exception knows its own HTTP status code.
- A single catch target — `GlobalExceptionHandler` can catch `AppException` once and handle ALL business errors uniformly.
- Easy extensibility — adding new error types (e.g., `DuplicateUserException`) means creating one small class that extends `AppException`.

---

## 📁 File 8: `filevault/src/main/java/com/filevault/common/exception/AppException.java` (The Base Business Exception)

### What is this file?
The **parent class** for every custom business exception in our application. It extends `RuntimeException` (so it's unchecked) and adds an `HttpStatus` field so each exception knows which HTTP status code it should map to.

### Line-by-Line Breakdown:

#### `extends RuntimeException`
- Makes this an **unchecked exception** — controllers and services don't need `try/catch` or `throws` declarations.
- When thrown, the exception bubbles up through the call stack until `GlobalExceptionHandler` (Step 13) catches it.

#### `@Getter` on the class
- Lombok generates `getStatus()` so `GlobalExceptionHandler` can read the HTTP status code from any `AppException` subclass.

#### `private final HttpStatus status;`
- Each subclass sets this to its appropriate HTTP status code:
  - `ResourceNotFoundException` → `HttpStatus.NOT_FOUND` (404)
  - `StorageQuotaExceededException` → `HttpStatus.BAD_REQUEST` (400)
  - `RateLimitExceededException` → `HttpStatus.TOO_MANY_REQUESTS` (429)

#### The constructor: `public AppException(String message, HttpStatus status)`
- Calls `super(message)` — passes the error message up to Java's `RuntimeException`, which stores it in the standard `getMessage()` method.
- Stores the `HttpStatus` in our custom field.

#### Why no `@Builder` here?
- Exceptions are thrown with `throw new ResourceNotFoundException("File not found")`, not built with a builder.
- Builders are for DTOs that carry data. Exceptions are lightweight error signals — a simple constructor is cleaner.

---

## 💡 Core Concept: Handling Missing Data with `ResourceNotFoundException` (HTTP 404)

### The Problem: What happens when a database record doesn't exist?

Imagine a user calls `GET /api/v1/files/3fa85f64-5717-4562-b3fc-2c963f66afa6` with a UUID that was deleted or never existed.

In naive code:
```java
// ❌ BAD: Returns null, causing a NullPointerException later
UserFile file = fileRepository.findById(id).orElse(null);
file.getFilename(); // 💥 CRASH: NullPointerException → HTTP 500 Internal Server Error
```
To the user, HTTP 500 means: *"The server is broken or buggy."*  
In reality, the server is completely fine — the user simply requested something that does not exist. The correct HTTP response is **`404 Not Found`**.

### The Spring Boot / JPA Modern Idiom: `Optional.orElseThrow()`

Spring Data JPA returns `Optional<T>` from database lookups (`findById()`). With a custom exception, finding or throwing is an elegant one-liner:

```java
// ✅ PRODUCTION STANDARD: Clean, descriptive, self-documenting
UserFile file = fileRepository.findById(id)
    .orElseThrow(() -> new ResourceNotFoundException("File", "id", id));
```
If the file exists, execution continues seamlessly. If it doesn't, `ResourceNotFoundException` is thrown, halting execution and informing `GlobalExceptionHandler` to respond with HTTP 404.

### Why Provide Multiple Constructors?

1. **Simple Constructor**: `new ResourceNotFoundException("File not found")`
   - Useful for quick, arbitrary custom messages.
2. **Parameterized Constructor**: `new ResourceNotFoundException("User", "email", "john@example.com")`
   - Formats automatically into: `"User not found with email: 'john@example.com'"`.
   - Eliminates repetitive `String.format()` calls across your Service layer and guarantees consistent wording in all 404 errors.

---

## 📁 File 9: `filevault/src/main/java/com/filevault/common/exception/ResourceNotFoundException.java` (The 404 Exception)

### What is this file?
A specialized subclass of `AppException` thrown whenever a requested entity (a user, file, folder, share link, or CAS blob) cannot be found in the database or storage subsystem. It automatically binds to **`HttpStatus.NOT_FOUND` (404)**.

### Line-by-Line Breakdown:

#### `package com.filevault.common.exception;`
- Belongs to the common exception package so all application modules (Auth, File, Share, Admin) can reuse it.

#### `public class ResourceNotFoundException extends AppException`
- Inherits from `AppException` (Step 8).
- Because `AppException` extends `RuntimeException`, this is unchecked — no messy `throws` clauses needed.

#### Constructor 1: `public ResourceNotFoundException(String message)`
- Calls `super(message, HttpStatus.NOT_FOUND)`.
- Passes the custom message and hardcodes `HttpStatus.NOT_FOUND` (404) into the base class.

#### Constructor 2: `public ResourceNotFoundException(String resourceName, String fieldName, Object fieldValue)`
- Formats a standard message: `"%s not found with %s: '%s'"`.
- Example output:
  - `new ResourceNotFoundException("UserFile", "id", fileId)`  
    → `"UserFile not found with id: 'c9b19f6a-...'"`
  - `new ResourceNotFoundException("User", "username", "alice")`  
    → `"User not found with username: 'alice'"`
- Accepts `Object fieldValue` so you can pass UUIDs, Strings, Longs, or any identifier type without manual `.toString()` conversion.