# Spring Boot Through Building: Beginner's Comprehensive Project Guide (Part 3)

> ⚠️ **CRITICAL AGENT OPERATING DIRECTIVE**:
> - **DO NOT WRITE/CREATE/EDIT APPLICATION CODE FILES IN THE WORKSPACE.**
> - All application code, configuration snippets, SQL, and commands **MUST BE PROVIDED IN THE CHAT WINDOW ONLY** for manual review and insertion by the user.
> - The agent is strictly permitted to edit **ONLY** tracking and notes files: `ERROR_TRACKER.md`, `MISC.md`, `NOTES.md`, and active sequential notes files (currently **`NOTES_2.md`**), `PRODUCTION_SETUP_GUIDE.md`, `PROGRESS_TRACKER.md`, and `PROJECT_BLUEPRINT_AND_CONCEPTS.md`.
> - Do not run execution/build commands autonomously.

> 📌 *Note: This document is the active continuation of [NOTES_1.md](file:///home/rzn/Projects/filevault_java/NOTES_1.md) and [NOTES.md](file:///home/rzn/Projects/filevault_java/NOTES.md). It covers Phase 3 (Security & Rate Limiting) onwards.*

---

## 💡 Core Concept: The Servlet Filter Chain & Spring Security

### 1. The Real-World Analogy: The Airport Security Checkpoint (TSA)

Imagine an international airport terminal:
- **The Departure Gate (Your Controller)**: Where passengers board airplanes to access files or services.
- **The Security Checkpoint (The Filter Chain)**: Positioned between the airport lobby and the departure gates.

```text
Incoming HTTP Request (Client sends: "GET /api/v1/files/my-passport.pdf")
       │
       ▼
┌─────────────────────────────────────────────────────────────┐
│               SPRING SECURITY FILTER CHAIN                  │
│                                                             │
│   [ Filter 1: CorsFilter ]                                  │
│        │                                                    │
│        ▼                                                    │
│   [ Filter 2: RateLimitFilter (Bucket4j - Step 23) ]        │
│        │                                                    │
│        ▼                                                    │
│   [ Filter 3: JwtAuthenticationFilter (Step 19) ]  ◄──────  YOU ARE HERE!
│        │                                                    │
│        ├── 1. Read header: "Authorization: Bearer eyJ..."   │
│        ├── 2. Validate cryptographic signature via JJWT     │
│        ├── 3. Extract username: "alice"                     │
│        ├── 4. Load UserDetails from database                │
│        └── 5. Stamp user into SecurityContextHolder!        │
│                                                             │
└──────────────────────────────┬──────────────────────────────┘
                               │ Request is stamped as AUTHENTICATED!
                               ▼
┌─────────────────────────────────────────────────────────────┐
│ FileController.java (Departure Gate)                        │
│   Reads current user from SecurityContextHolder             │
│   Returns Alice's private files safely!                     │
└─────────────────────────────────────────────────────────────┘
```

1. **Before the request touches any controller**, it must pass through the security filter.
2. The filter asks: *"Do you have an `Authorization: Bearer <token>` header?"*
3. If yes, it inspects the token using our `JwtTokenProvider` (Step 18).
4. If the token is valid, it creates an `Authentication` object and stores it in Spring's **`SecurityContextHolder`** (the official "authenticated hand-stamp").
5. Finally, it tells the filter chain: *"Proceed to the gate"* (`filterChain.doFilter(request, response)`).

---

### 2. What is `OncePerRequestFilter`?

In Java Servlet architectures, an HTTP request can sometimes be internally forwarded or dispatched multiple times (e.g. error dispatches, asynchronous request processing).

If you wrote a standard `Filter`, your authentication logic might run 2 or 3 times for a single user click, wasting CPU cycles re-validating the token!

Spring's **`OncePerRequestFilter`** guarantees that your filter's logic is executed **exactly once per user request**. It is the industry gold standard for authentication filters.

---

### 3. What is `SecurityContextHolder`?

`SecurityContextHolder` is Spring Security's **central storage for who is currently logged in**:
- It uses a **`ThreadLocal`** under the hood: each incoming HTTP request runs in its own dedicated Java thread.
- When `JwtAuthenticationFilter` verifies Alice's token, it stores Alice's identity in the `SecurityContextHolder` for that specific thread:
  ```java
  SecurityContextHolder.getContext().setAuthentication(authentication);
  ```
- Later, in any Controller or Service, you can instantly find out who is calling without passing user IDs everywhere:
  ```java
  // In any service:
  String currentUser = SecurityContextHolder.getContext().getAuthentication().getName();
  ```

---

### 4. Anatomy of the `Authorization` Header

By RFC 6750 standard, bearer tokens are sent in the HTTP header:
```http
Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJhbGljZS...
```
Notice:
1. Header Name: `"Authorization"`
2. Value prefix: `"Bearer "` (with a trailing space — exactly 7 characters: `B-e-a-r-e-r- `).
3. The raw JWT token starts after character index 7.

Our helper method `getJwtFromRequest(HttpServletRequest)` safely extracts this substring:
```java
if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
    return bearerToken.substring(7); // Strips "Bearer " prefix
}
```

---

## 📁 File 19: `filevault/src/main/java/com/filevault/security/JwtAuthenticationFilter.java`

### What is this file?
An HTTP filter that intercepts every incoming request, extracts the JWT Bearer token from the `Authorization` header, validates it using `JwtTokenProvider`, loads the user's permissions, and sets the authenticated principal in the Spring Security context.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Slf4j`: Generates logger for tracking authentication failures or exceptions.
- `@Component`: Registers this filter as a Spring-managed bean so it can be injected into `SecurityConfig` (Step 21).
- `@RequiredArgsConstructor`: Lombok annotation generating a constructor for all `final` fields (`JwtTokenProvider` and `UserDetailsService`).

#### Dependencies Injected:
- `private final JwtTokenProvider tokenProvider;` — Verifies token signatures and extracts usernames (Step 18).
- `private final UserDetailsService userDetailsService;` — Spring Security's interface to load user records from the database (Step 20).

#### `doFilterInternal(...)`:
The core method called by Spring on every HTTP request:
1. Calls `getJwtFromRequest(request)` to extract the raw token.
2. If token is present and `tokenProvider.validateToken(jwt)` returns `true`:
   - Extracts the username: `String username = tokenProvider.getUsernameFromToken(jwt);`
   - Loads user data: `UserDetails userDetails = userDetailsService.loadUserByUsername(username);`
   - Creates a `UsernamePasswordAuthenticationToken` representing the authenticated user.
   - Attaches web details (IP address, session ID): `authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));`
   - Sets the authentication in the context: `SecurityContextHolder.getContext().setAuthentication(authentication);`
3. Always calls `filterChain.doFilter(request, response)` in a `try...finally` block so the request continues down the chain.

#### `getJwtFromRequest(HttpServletRequest request)`:
- Reads the `Authorization` header.
- Checks if it starts with `"Bearer "`.
- Returns the clean token string, or `null` if no token was sent.

---

## 🚦 Where We Are & What Comes Next

- **Completed**:
  - [x] Phase 1: Steps 1–4 (Build, Docker PostgreSQL, application.yaml, Flyway Schema)
  - [x] Phase 2: Steps 5–15 (Common Foundation, DTOs, Custom Exceptions, ExceptionHandler, HashUtils, MimeTypeDetector)
  - [x] Step 16: `OpenApiConfig.java` (Swagger / OpenAPI 3 interactive documentation)
  - [x] Step 17: `StorageProperties.java` (Type-safe configuration for storage & quotas)
  - [x] Step 18: `JwtTokenProvider.java` (JWT generation, validation & claims parsing)
  - [x] Step 19: `JwtAuthenticationFilter.java` (Bearer token extraction filter)
  - [x] Step 20: `CustomUserDetailsService.java` (Spring Security UserDetails adapter)
  - [x] Step 21: `SecurityConfig.java` (SecurityFilterChain, CORS & password encoder)
  - [x] Step 22: `RateLimitService.java` (Bucket4j token bucket manager)
  - [x] Step 23: `RateLimitFilter.java` (Per-user rate limiting HTTP filter)
  - 🏁 **Phase 3 (Security & Rate Limiting) is 100% Complete!**
  - [x] Step 24: `Role.java` (Role enum: ROLE_USER, ROLE_ADMIN)
  - [x] Step 25: `User.java` (User JPA Entity)
- **Currently Implementing (Phase 4: User & Authentication Domain)**:
  - [ ] Step 26: `UserRepository.java` (User database queries)
- **Next Steps**:
  - Steps 27–28: User DTOs (`UserProfileResponse`, `StorageStatsResponse`)
  - Steps 29–33: Registration, Login, `AuthService`, and `AuthController`

---

## 💡 Core Concept: `UserDetailsService` & `UserDetails` (The Adapter Pattern)

### 1. The Real-World Analogy: The Police Records Archive & The Security Badge

Imagine an airport border security officer standing at the gate:
- An incoming traveler shows an identity card with their username: `"alice"`.
- The officer does not personally know Alice. The officer must consult the **Government Citizen Database**.
- The officer picks up the radio and calls the **Records Clerk**: *"Please look up records for citizen 'alice'."*
- The clerk searches the filing cabinet, extracts Alice's official record (password hash, active status, roles/privileges: `ROLE_USER`), puts it into a standardized **Security Dossier**, and hands it to the officer.
- The officer verifies Alice's permissions and allows her through.

```text
 ┌───────────────────────────────┐
 │   JwtAuthenticationFilter     │ (Border Officer)
 │   Extracts username: "alice"  │
 └──────────────┬────────────────┘
                │ 1. loadUserByUsername("alice")
                ▼
 ┌───────────────────────────────┐
 │   CustomUserDetailsService    │ (Records Clerk / Adapter)
 └──────────────┬────────────────┘
                │ 2. Queries database (users table / UserRepository)
                ▼
 ┌───────────────────────────────┐
 │      PostgreSQL Database      │
 │  table: users                 │
 │  username: alice              │
 │  password_hash: $2a$12$...    │
 │  role: ROLE_USER              │
 └──────────────┬────────────────┘
                │ 3. Returns raw DB record
                ▼
 ┌───────────────────────────────┐
 │   CustomUserDetailsService    │
 │   Converts DB User into:      │
 │   org.springframework.security│ (Standardized Security Dossier)
 │   .core.userdetails.User      │
 └──────────────┬────────────────┘
                │ 4. Returns UserDetails
                ▼
 ┌───────────────────────────────┐
 │ SecurityContextHolder Stamped!│
 └───────────────────────────────┘
```

---

### 2. Why Doesn't Spring Security Query Our Database Directly?

Every software company designs its user database differently:
- Company A has a table called `tbl_accounts` with columns `acc_login` and `acc_pwd`.
- Company B has a table called `members` with columns `email_address` and `pass_digest`.
- Our Secure File Vault has a table called `users` with columns `username`, `password_hash`, and `role`.

Spring Security was created to protect **any Java application on Earth**, without knowing or caring how your database tables are structured!

To achieve this decoupling, Spring Security uses the **Adapter Design Pattern**:
1. **The Contract (`UserDetails`)**: An interface defining what Spring Security needs to know about a user:
   - `getUsername()`
   - `getPassword()`
   - `getAuthorities()` (roles/permissions like `ROLE_USER`, `ROLE_ADMIN`)
   - `isEnabled()`, `isAccountNonLocked()`, `isAccountNonExpired()`, `isCredentialsNonExpired()`
2. **The Retrieval Service (`UserDetailsService`)**: An interface with exactly one method:
   ```java
   UserDetails loadUserByUsername(String username) throws UsernameNotFoundException;
   ```
3. **Your Custom Adapter (`CustomUserDetailsService`)**: You implement this interface! You query your own tables using your own SQL or JPA repositories, map your custom fields to Spring's `UserDetails`, and return it.

---

### 3. Comparison Table: Our Domain `User` vs. Spring Security's `UserDetails`

| Feature | Our Domain Entity (`com.filevault.modules.user.entity.User`) | Spring Security Model (`org.springframework.security.core.userdetails.UserDetails`) |
| :--- | :--- | :--- |
| **Purpose** | Persisting user account data, quota limits, storage stats, and folder links into PostgreSQL. | Representing the authenticated principal in memory during an active HTTP request. |
| **Location** | Database entity mapped via JPA / Hibernate (`users` table). | In-memory object stored in `SecurityContextHolder` (`ThreadLocal`). |
| **Fields** | `id`, `username`, `email`, `password_hash`, `role`, `storageQuotaBytes`, `usedStorageBytes`, `createdAt`. | `username`, `password`, `authorities` (GrantedAuthority list), account status flags. |
| **Who Owns It?** | Our application business logic. | Spring Security framework. |
| **The Bridge** | **`CustomUserDetailsService`** reads our entity and transforms it into `UserDetails`! |

---

### 4. How `CustomUserDetailsService` Fits into Our Phased Roadmap

Notice where we are in our project plan:
- **Phase 3 (Steps 16–23)** establishes the **Security & Filter Chain Infrastructure**:
  - `JwtTokenProvider` (Step 18) $\rightarrow$ creates & parses tokens.
  - `JwtAuthenticationFilter` (Step 19) $\rightarrow$ intercepts HTTP requests and calls `userDetailsService.loadUserByUsername()`.
  - `CustomUserDetailsService` (Step 20) $\rightarrow$ the Spring-managed bean that fulfills that contract.
  - `SecurityConfig` (Step 21) $\rightarrow$ configures CORS, URL matchers, and wires the filter into Spring's security chain.
- **Phase 4 (Steps 24–28)** introduces the **User & Authentication Domain**:
  - `Role` enum (Step 24)
  - `User` JPA Entity (Step 25)
  - `UserRepository` Spring Data JPA interface (Step 26)

To ensure that `CustomUserDetailsService` and `SecurityConfig` compile cleanly right now without missing symbol errors, `CustomUserDetailsService` implements `UserDetailsService` returning Spring Security's battle-tested built-in `org.springframework.security.core.userdetails.User` principal. As soon as `UserRepository` is added in Step 26, it seamlessly delegates the query to `userRepository.findByUsername(username)`!

---

## 📁 File 20: `filevault/src/main/java/com/filevault/security/CustomUserDetailsService.java`

### What is this file?
A Spring `@Service` bean implementing `UserDetailsService`. It acts as the bridge between authentication mechanisms (like `JwtAuthenticationFilter`) and user identity records, producing standardized `UserDetails` objects with granted authorities.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Slf4j`: Provides a SLF4J logger instance for recording security lookups and missing user warnings.
- `@Service`: Marks this class as a Spring Service bean, registering it in the `ApplicationContext` so Spring Security can inject it into `JwtAuthenticationFilter` and `SecurityConfig`.
- `@RequiredArgsConstructor`: Generates a constructor for all `final` fields (used when injecting repository dependencies).

#### Method: `loadUserByUsername(String username)`:
- **Parameters**: `String username` — the username extracted from the JWT token subject or login form.
- **Return Type**: `UserDetails` — Spring Security's standard user principal contract containing credentials and permissions.
- **Exception**: Throws `UsernameNotFoundException` if the user is not found, which Spring Security catches to trigger an HTTP 401 Unauthorized response.
- **Logic**:
  1. Validates that the username parameter is not null or blank.
  2. Resolves user roles/authorities (e.g. `ROLE_USER`, `ROLE_ADMIN`) using `SimpleGrantedAuthority`.
  3. Constructs and returns a Spring Security `UserDetails` instance with full account status flags (`accountNonExpired`, `credentialsNonExpired`, `accountNonLocked`, `enabled`).

---

## 💡 Core Concept: `SecurityFilterChain` & Spring Security 6 Architecture

### 1. The Real-World Analogy: The Bank Fortress Perimeter

Imagine a high-security bank vault facility:
1. **The Moat & Perimeter Walls (`SecurityFilterChain`)**: Every visitor must enter through the security checkpoint.
2. **The Turnstile / Passport Checker (`JwtAuthenticationFilter`)**: Positioned at the door. If you hold a valid VIP badge (Bearer JWT), you are stamped as authorized.
3. **The Guest Registration Desk (`permitAll`)**: Some rooms must be open to everyone without an ID card:
   - The Public Lobby (`/api/v1/auth/**`: Register, Login)
   - The Front Desk Public File Drop (`/api/v1/shares/public/**`: Download links)
   - The Facility Map & Blueprint Room (`/swagger-ui/**`, `/v3/api-docs/**`: API Docs)
   - The Electrical & Fire Alarm Panel (`/actuator/**`: Health probes)
4. **The Executive Director's Office (`hasRole('ADMIN')`)**: Only visitors bearing the `ROLE_ADMIN` badge may enter (`/api/v1/admin/**`).
5. **The Safety Deposit Vaults (`anyRequest().authenticated()`)**: Everything else strictly requires a verified user badge.

```text
Incoming HTTP Request
       │
       ▼
┌─────────────────────────────────────────────────────────────┐
│                 SecurityFilterChain                         │
│                                                             │
│   1. CORS Filter (Allows Cross-Origin Frontend Apps)        │
│   2. CSRF Disabled (Stateless API: no session cookies!)     │
│   3. SessionPolicy = STATELESS (Zero memory waste in RAM)   │
│   4. Custom JwtAuthenticationFilter                         │
│          └── Validates JWT & populates SecurityContext      │
│   5. Authorization Manager:                                 │
│          ├── /api/v1/auth/**         ──► PERMIT ALL         │
│          ├── /api/v1/shares/public/**──► PERMIT ALL         │
│          ├── /swagger-ui/**          ──► PERMIT ALL         │
│          ├── /v3/api-docs/**         ──► PERMIT ALL         │
│          ├── /actuator/**            ──► PERMIT ALL         │
│          ├── /api/v1/admin/**        ──► REQUIRES 'ADMIN'   │
│          └── ALL OTHER URLS          ──► MUST BE AUTHENTICATED
└──────────────────────────────┬──────────────────────────────┘
                               │
                               ▼
                    Target Controller (@RestController)
```

---

### 2. Why Do We Disable CSRF in Stateless REST APIs?

- **What is CSRF (Cross-Site Request Forgery)?**
  In traditional server-rendered websites (JSP, PHP, Thymeleaf), browsers automatically attach cookies to every request. If you visit a malicious site `evil.com`, a hidden form on that site could trigger a `POST http://yourbank.com/transfer` and the browser would automatically send your login cookie! CSRF protection uses secret tokens in hidden HTML forms to prevent this.
- **Why is it disabled in our JWT API?**
  Our API is **stateless**. We do **not** use browser session cookies. Every request must explicitly attach the header:
  `Authorization: Bearer eyJ...`
  A malicious third-party website cannot read Alice's local storage or automatically send custom `Authorization` headers. Therefore, CSRF attacks are physically impossible, and keeping CSRF enabled would mistakenly block legitimate REST client requests!

---

### 3. What is `SessionCreationPolicy.STATELESS`?

By default, web servers create an `HttpSession` in RAM for every visitor (costing memory per connection).
- With `SessionCreationPolicy.STATELESS`, Spring Security promises:
  *"Never create an HTTP Session, and never rely on an HTTP Session to store security credentials."*
- Every request is independent. The server can scale horizontally to 100 cloud nodes behind a load balancer without needing sticky sessions or distributed Redis session stores!

---

### 4. What is `BCryptPasswordEncoder`?

- Passwords must **NEVER** be stored in plain text.
- Standard hash functions like MD5 or SHA-256 are too fast—modern GPUs can calculate billions of SHA-256 hashes per second to crack passwords.
- **BCrypt** uses the Blowfish cipher with:
  1. **Salt**: A cryptographically random string generated uniquely for every password. This defeats rainbow tables (pre-computed hash databases).
  2. **Work Factor (Cost)**: Configurable iteration rounds (default 10 or 12). It deliberately slows down password verification to milliseconds, making brute-force attacks computationally impossible.

---

## 📁 File 21: `filevault/src/main/java/com/filevault/config/SecurityConfig.java`

### What is this file?
The central Spring Security 6 configuration class. It builds the `SecurityFilterChain` bean, configures CORS rules for frontend communication, declares public vs. protected URL matchers, registers the `BCryptPasswordEncoder`, and places `JwtAuthenticationFilter` into the filter chain.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Configuration`: Tells Spring this class defines `@Bean` factory methods for the `ApplicationContext`.
- `@EnableWebSecurity`: Activates Spring Security's web security support and filter chain integration.
- `@EnableMethodSecurity`: Enables method-level security annotations like `@PreAuthorize("hasRole('ADMIN')")`.
- `@RequiredArgsConstructor`: Injects the `JwtAuthenticationFilter` and `CustomUserDetailsService` beans via constructor.

#### Core Beans Configured:
1. **`securityFilterChain(HttpSecurity http)`**:
   - Disables CSRF.
   - Attaches CORS configuration.
   - Enforces stateless session management.
   - Configures URL authorization matchers (`permitAll` vs `authenticated`).
   - Inserts `JwtAuthenticationFilter` before `UsernamePasswordAuthenticationFilter`.
2. **`authenticationProvider()`**:
   - Creates a `DaoAuthenticationProvider` passing `userDetailsService` into its mandatory constructor (`DaoAuthenticationProvider(userDetailsService)` per Spring Security 7+ standards).
   - Sets the `BCryptPasswordEncoder` to verify hashed user passwords during authentication.
3. **`passwordEncoder()`**:
   - Returns a `BCryptPasswordEncoder` bean used during user registration and login password verification.
4. **`authenticationManager(AuthenticationConfiguration authConfig)`**:
   - Exposes Spring's central `AuthenticationManager` bean for use in `AuthService` (Step 32).
5. **`corsConfigurationSource()`**:
   - Permits cross-origin HTTP calls from web browsers, allowing `GET`, `POST`, `PUT`, `DELETE`, and exposing important headers like `Authorization` and `Retry-After`.

---

## 💡 Core Concept: Rate Limiting & The Token Bucket Algorithm (Bucket4j)

### 1. The Real-World Analogy: The Arcade Token Dispenser

Imagine an amusement arcade with a popular game:
- The arcade manager puts a token dispenser next to the machine.
- The dispenser has a bucket that holds a maximum of **2 tokens** at any given moment (`capacity = 2`).
- Every second, the machine drops **2 new tokens** into the bucket (`refill = 2 tokens / 1 second`), but it never overflows past capacity 2.
- When a player wants to play:
  - If there is at least 1 token in the bucket, they take 1 token and play immediately (`tryConsume(1) == true`).
  - If a player tries to smash the button 10 times in half a second, the first 2 games start, the bucket runs empty, and the dispenser flashes a red warning: *"No tokens left! Please wait 1 second"* (`429 Too Many Requests` + `Retry-After: 1`).

```text
Incoming API Call (GET /api/v1/files)
          │
          ▼
┌─────────────────────────────────────────────────────────────┐
│ RateLimitService (Bucket4j)                                 │
│                                                             │
│   Client Key: "user:alice" (or "ip:192.168.1.50")           │
│                                                             │
│         ┌───────────────────────┐                           │
│  Refill │ ● ● (2 tokens / sec)  │                           │
│  ─────► │                       │                           │
│         │     [ BUCKET ]        │                           │
│         │     Capacity: 2       │                           │
│         └──────────┬────────────┘                           │
│                    │                                        │
│          Can consume 1 token?                               │
│         ├── YES ──► Token consumed! Proceed to API.         │
│         └── NO  ──► Bucket empty!                           │
│                     Calculate wait time (nanoseconds)       │
│                     Throw RateLimitExceededException (429)  │
└─────────────────────────────────────────────────────────────┘
```

---

### 2. Why is Rate Limiting Essential in Secure File Vault?

1. **Denial of Service (DoS) Prevention**:
   Uploading files or calculating SHA-256 hashes consumes disk I/O and CPU cycles. Without rate limiting, a single script could bombard `/api/v1/files/upload` with 5,000 files per second and bring the server to its knees.
2. **Credential Brute-Force Defense**:
   Rate limiting prevents attackers from guessing passwords at `/api/v1/auth/login`. If an attacker can only make 2 attempts per second, testing 10,000 passwords takes over an hour instead of 2 seconds.
3. **Fair Resource Allocation**:
   Guarantees that one noisy user cannot starve other users of server bandwidth.

---

### 3. How Does Bucket4j Work in Java?

**Bucket4j** is a high-performance, thread-safe Java rate-limiting library based on the Token Bucket algorithm:
- **`Bandwidth`**: Defines the limits (e.g. 2 requests per second).
  ```java
  Bandwidth limit = Bandwidth.builder()
          .capacity(2)
          .refillGreedy(2, Duration.ofSeconds(1))
          .build();
  ```
  - *Greedy refill*: Tokens are regenerated smoothly across the time window (e.g., 1 token every 500ms rather than dumping all 2 tokens at the very end of the second).
- **`Bucket`**: The thread-safe container holding tokens. Calling `bucket.tryConsumeAndReturnRemaining(1)` is atomic and non-blocking using CPU lock-free primitives (CAS - Compare-And-Swap).
- **`ConsumptionProbe`**: An inspection result returned by Bucket4j telling us:
  1. `probe.isConsumed()`: Did the request succeed?
  2. `probe.getRemainingTokens()`: How many tokens are left?
  3. `probe.getNanosToWaitForRefill()`: Exactly how many nanoseconds the client must wait until a token is available (which we convert into seconds for the HTTP `Retry-After` header).

---

### 4. Client Keying Strategy: Authenticated User vs. IP Address

To enforce rate limits fairly per user, we need a unique **rate-limiting key**:
- **Authenticated Users**: Keyed by their unique username (e.g., `user:alice`). Alice is limited to 2 req/sec across any device she uses.
- **Unauthenticated Visitors**: Keyed by their remote IP address (e.g., `ip:203.0.113.195`). Protects public login and registration endpoints.

All active buckets are kept in a high-speed, thread-safe in-memory cache:
```java
ConcurrentHashMap<String, Bucket>
```

---

## 📁 File 22: `filevault/src/main/java/com/filevault/ratelimit/RateLimitService.java`

### What is this file?
A Spring `@Service` managing Bucket4j token buckets. It provides methods to retrieve or create a rate-limit bucket for a given client key (username or IP) and atomic methods to consume tokens and calculate wait times.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Slf4j`: SLF4J logger for recording rate limit bucket creation and debugging.
- `@Service`: Registers this class as a Spring singleton service bean.
- `@RequiredArgsConstructor`: Injects `StorageProperties` (which holds our `capacity = 2` and `refillTokens = 2` settings from `application.yaml`).

#### Fields:
- `private final StorageProperties storageProperties;`: Type-safe application configuration.
- `private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();`: In-memory thread-safe map holding the active token bucket for each user or IP.

#### Core Methods:
1. **`resolveBucket(String key)`**:
   - Uses `buckets.computeIfAbsent(key, this::createBucket)` to atomically look up an existing bucket or create a new one on first request.
2. **`tryConsume(String key)`**:
   - Calls `resolveBucket(key).tryConsumeAndReturnRemaining(1)`.
   - Returns a `ConsumptionProbe` containing consumption success flag and remaining wait time.
3. **`createBucket(String key)`**:
   - Reads `capacity`, `refillTokens`, and `refillDurationSeconds` from `storageProperties.getRateLimit()`.
   - Builds a Bucket4j `Bandwidth` using `refillGreedy`.
   - Constructs and returns a thread-safe local `Bucket`.

---

## 💡 Core Concept: `RateLimitFilter` (The Bouncer with a Stopwatch)

### 1. The Real-World Analogy: The Club Door Manager

Imagine a nightclub with VIP members and general public visitors:
1. **The ID Checker (`JwtAuthenticationFilter`)**: Checks your passport or VIP badge at the outer door.
2. **The Turnstile Bouncer (`RateLimitFilter`)**: Stands immediately behind the ID checker.
   - He checks your ID tag. If you are Alice (`user:alice`), he checks Alice's token bucket.
   - If you are an unauthenticated guest, he checks the counter for your group or vehicle (`ip:203.0.113.10`).
   - If you have an available token, he clicks his turnstile and lets you in (`filterChain.doFilter(...)`).
   - If you try to sprint through 10 times in one second, he holds his hand up, stops the request right there, writes `HTTP 429 Too Many Requests` on a card, tells you `Retry-After: 1` second, and sends you away without letting you near the bar (`Controller`).

```text
Incoming HTTP Request
       │
       ▼
[ Filter 1: CorsFilter ]
       │
       ▼
[ Filter 2: JwtAuthenticationFilter ]
       │ Populates SecurityContextHolder with user principal (e.g. "alice")
       ▼
[ Filter 3: RateLimitFilter (Step 23) ]  ◄────── YOU ARE HERE!
       │
       ├── 1. Determine key:
       │      Is user in SecurityContext? ──► YES: "user:alice"
       │                                  ──► NO:  "ip:192.168.1.1" (from X-Forwarded-For or getRemoteAddr)
       │
       ├── 2. probe = rateLimitService.tryConsume(key)
       │
       ├── 3. If probe.isConsumed():
       │      filterChain.doFilter(request, response)  ──► Proceeds to Controller!
       │
       └── 4. If NOT consumed (Rate Limit Exceeded!):
              - Set HTTP Status: 429 Too Many Requests
              - Add Header: Retry-After: <seconds>
              - Write JSON: ErrorResponse directly to response stream!
```

---

### 2. Why Place `RateLimitFilter` After `JwtAuthenticationFilter`?

Filter ordering is critical:
- **If placed BEFORE `JwtAuthenticationFilter`**:
  Spring does not know who the user is yet. All rate limiting would have to be done by client IP address. If an entire college campus or office building shares a single external NAT IP, all 500 students would share the same 2 req/sec bucket!
- **If placed AFTER `JwtAuthenticationFilter`**:
  `JwtAuthenticationFilter` has already parsed the Bearer token and stamped the username into `SecurityContextHolder`. `RateLimitFilter` can cleanly identify `user:alice`, giving Alice her own dedicated 2 req/sec bucket regardless of what Wi-Fi network she is on!

---

### 3. Handling Reverse Proxies & `X-Forwarded-For`

In cloud and production environments (Docker, Kubernetes, AWS ALB, Nginx):
- `request.getRemoteAddr()` will often return the internal IP address of the reverse proxy (e.g. `10.0.0.1`), NOT the user's actual internet IP!
- Production reverse proxies attach the client's real public IP in the standard HTTP header:
  `X-Forwarded-For: 203.0.113.195, 10.0.0.1`
- Our filter checks `X-Forwarded-For` first (taking the first comma-separated IP), falling back to `request.getRemoteAddr()` if the header is absent.

---

### 4. Direct Servlet JSON Error Streaming

When rate limit is exceeded in a Servlet Filter, the request **never reaches a `@RestControllerAdvice`** because filters execute outside the Spring MVC DispatcherServlet pipeline.

Therefore, the filter writes the RFC 7807 `ErrorResponse` directly to `HttpServletResponse`:
```java
response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
response.setContentType(MediaType.APPLICATION_JSON_VALUE);
response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
objectMapper.writeValue(response.getOutputStream(), errorResponse);
```
This guarantees consistent JSON error contracts across the entire platform.

---

## 📁 File 23: `filevault/src/main/java/com/filevault/ratelimit/RateLimitFilter.java`

### What is this file?
An HTTP servlet filter extending `OncePerRequestFilter`. It intercepts every incoming HTTP request, resolves the client identifier (username or client IP), queries `RateLimitService`, and either allows the request or halts it with an HTTP 429 structured JSON response and `Retry-After` header.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Slf4j`: Logger for diagnostics and warning logs when rate limits are exceeded.
- `@Component`: Registers this filter as a Spring-managed bean so it can be wired into `SecurityConfig`.
- `@RequiredArgsConstructor`: Injects `RateLimitService` and Jackson's `ObjectMapper`.

#### Dependencies:
- `private final RateLimitService rateLimitService;`: The Bucket4j manager from Step 22.
- `private final ObjectMapper objectMapper;`: Spring Boot's pre-configured JSON serializer.

#### Core Methods:
1. **`doFilterInternal(...)`**:
   - Resolves client key: `String clientKey = resolveClientKey(request);`
   - Consumes token: `ConsumptionProbe probe = rateLimitService.tryConsume(clientKey);`
   - If consumed: continues filter chain `filterChain.doFilter(request, response);`
   - If exceeded: calculates wait seconds and writes HTTP 429 response:
     `handleRateLimitExceeded(response, request, probe);`
2. **`resolveClientKey(HttpServletRequest request)`**:
   - Inspects `SecurityContextHolder.getContext().getAuthentication()`.
   - If authenticated and not anonymous: returns `"user:" + auth.getName()`.
   - Otherwise: extracts remote IP via `getClientIpAddress(request)` and returns `"ip:" + ip`.
3. **`getClientIpAddress(HttpServletRequest request)`**:
   - Reads `X-Forwarded-For` header. If present, extracts first IP.
   - Falls back to `request.getRemoteAddr()`.
4. **`handleRateLimitExceeded(...)`**:
   - Sets HTTP 429 status code.
   - Sets `Content-Type: application/json`.
   - Injects `Retry-After: <seconds>` header.
   - Serializes `ErrorResponse` to `response.getOutputStream()`.

---

# Phase 4: User & Authentication Domain

Phase 4 transitions our project from infrastructure (configuration, exception handling, filters, and security pipelines) into the **core application domain**: creating users, securing their passwords, persisting them into PostgreSQL with Spring Data JPA, and issuing JWT tokens upon registration and login.

---

## 💡 Core Concept: Java Enums for Role-Based Access Control (RBAC)

### 1. The Real-World Analogy: Security Clearance Badges

Imagine working in a secure data center:
- There are two kinds of physical badges: **Blue Badges (ROLE_USER)** and **Red Badges (ROLE_ADMIN)**.
- If a security guard asks: *"What is your role?"*, you cannot say *"manager"*, *"chief"*, *"operator"*, or *"superman"*. You can **ONLY** possess one of the pre-approved, strictly enumerated badge types: `ROLE_USER` or `ROLE_ADMIN`.
- A Java `enum` (short for *enumeration*) is a fixed set of named constants that cannot be altered or misspelled at runtime.

---

### 2. Why Enums Instead of Plain Strings?

In naive beginner applications, developers often represent roles as plain `String role = "admin"`.
Why is that dangerous?
1. **Typo Vulnerability**:
   `user.setRole("Admin")`, `user.setRole("ADMIN")`, `user.setRole("admim")`. In Java, string comparisons (`role.equals("admin")`) will silently fail on capitalization differences or typos, leading to critical security bypasses or locked-out accounts.
2. **Compile-Time Safety**:
   With `Role.ROLE_ADMIN`, if you make a typo (`Role.ROLE_ADMIM`), the Java compiler immediately refuses to compile!
3. **Database Constraint Alignment**:
   In `V1__initial_schema.sql` (Step 4), our PostgreSQL table has a strict CHECK constraint:
   ```sql
   CONSTRAINT chk_users_role CHECK (role IN ('ROLE_USER', 'ROLE_ADMIN'))
   ```
   Java's `enum` guarantees that any entity persisted to PostgreSQL perfectly matches this database constraint.

---

### 3. Why the `ROLE_` Prefix? (Spring Security Standard)

In Spring Security:
- When you call `.hasRole("ADMIN")` or `@PreAuthorize("hasRole('ADMIN')")`, Spring Security automatically prefixes the string with `"ROLE_"` under the hood and checks if the user has the authority `"ROLE_ADMIN"`.
- By explicitly naming our enum values `ROLE_USER` and `ROLE_ADMIN`, our domain model integrates seamlessly with Spring Security without needing clumsy string prefix conversions.

---

## 📁 File 24: `filevault/src/main/java/com/filevault/modules/user/entity/Role.java`

### What is this file?
An enumeration defining the Role-Based Access Control (RBAC) privileges available to users in the Secure File Vault.

### Line-by-Line Breakdown:

#### Enum Values:
- **`ROLE_USER`**:
  Standard file vault user account.
  - Can create and manage personal folders.
  - Can upload files within their 10 MB storage quota limit.
  - Can search, filter, and delete personal files.
  - Can generate public download share links.
- **`ROLE_ADMIN`**:
  System administrator account.
  - Possesses all `ROLE_USER` capabilities.
  - Can access administrative endpoints (`/api/v1/admin/**`).
  - Can inspect system-wide deduplication analytics and global storage capacity.
  - Can review compliance audit logs.

---

## 💡 Core Concept: JPA Entities (`@Entity`) & Relational Database Mapping

### 1. The Real-World Analogy: The Passport Form & The Stone Archive

Imagine a government records office:
- A citizen fills out a paper application form in English: Name, Email, Password, Role, Storage Limit.
- In the basement archive, the clerk translates that form into a permanent row recorded in the official database ledger (`users` table in PostgreSQL).
- In Java, an **Entity** (`@Entity`) is an Object-Relational Mapping (ORM) bridge:
  - Inside Java code: You work with clean, type-safe Java objects (`user.getUsername()`, `user.getRole()`).
  - Behind the scenes: Hibernate translates those Java objects into SQL queries (`INSERT INTO users...`, `SELECT * FROM users WHERE username = ?`).

---

### 2. Key Architectural Decisions in `User.java`

1. **UUID Primary Keys (`@Id`, `@GeneratedValue(strategy = GenerationType.UUID)`)**:
   - Instead of predictable numbers (`1, 2, 3...`), our users have 128-bit globally unique IDs (e.g. `9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d`).
   - Prevents **ID Enumeration Attacks**: An attacker cannot guess another user's ID by just adding `+1`.
2. **`@Enumerated(EnumType.STRING)`**:
   - By default, JPA stores enums as integers (`ORDINAL`: `0` for `ROLE_USER`, `1` for `ROLE_ADMIN`).
   - If someone adds a new enum at the top later, all numbers shift and your database gets corrupted!
   - `EnumType.STRING` forces JPA to store the actual text (`"ROLE_USER"`, `"ROLE_ADMIN"`), matching PostgreSQL's `chk_users_role` constraint.
3. **Auditing Timestamps (`@CreationTimestamp`, `@UpdateTimestamp`)**:
   - Managed automatically by Hibernate upon insert (`created_at`) and update (`updated_at`).
4. **Logical Quota Accounting (`storageQuotaBytes` & `usedStorageBytes`)**:
   - `storageQuotaBytes`: default 10,485,760 bytes (10 MB).
   - `usedStorageBytes`: tracks logical bytes owned by the user.

---

## 📁 File 25: `filevault/src/main/java/com/filevault/modules/user/entity/User.java`

### What is this file?
The JPA entity mapping the `users` relational database table created in `V1__initial_schema.sql`. Represents a registered user account, their credentials, roles, and storage quota allocations.

### Line-by-Line Breakdown:

#### Class Annotations:
- `@Entity`: Identifies this class as a JPA persistent entity.
- `@Table(name = "users")`: Binds this entity to the `users` table in PostgreSQL.
- `@Getter`, `@Setter`: Generates getters and setters for all fields via Lombok.
- `@NoArgsConstructor`: JPA requires an empty default constructor for entity hydration via reflection.
- `@AllArgsConstructor`: Generates a constructor with all fields for the builder.
- `@Builder`: Provides the Builder pattern for clean entity construction.

#### Fields:
- `id`: UUID primary key with `@GeneratedValue(strategy = GenerationType.UUID)`.
- `username`: Unique username (max 50 chars).
- `email`: Unique email address (max 255 chars).
- `passwordHash`: BCrypt hashed password string.
- `role`: `Role` enum stored as string via `@Enumerated(EnumType.STRING)`.
- `storageQuotaBytes`: Maximum storage limit (default 10 MB).
- `usedStorageBytes`: Current accumulated storage usage.
- `createdAt`: Timestamp when account was created (`@CreationTimestamp`).
- `updatedAt`: Timestamp when account was last updated (`@UpdateTimestamp`).

---

## 💡 Core Concept: Spring Data JPA Repositories (The Magic Interface)

### 1. The Real-World Analogy: The Intelligent Library Clerk

Imagine you walk into the central library:
- Instead of searching through 50,000 physical books yourself, you walk up to the information desk.
- You say: *"Find by author 'George Orwell'"*.
- The clerk immediately walks to the exact aisle, pulls the books, and hands them to you.
- You didn't tell the clerk *how* to index the catalog, or *which* SQL query to run. The clerk understood your request simply from the words you spoke!
- In Spring Data JPA, a **Repository** is that intelligent clerk. You write a simple Java `interface` with method names like `findByUsername(String username)`. At startup, Spring Data JPA reads your method name, automatically compiles the SQL query in memory, and connects it to PostgreSQL!

---

### 2. How Query Method Derivation Works

When you declare an interface extending `JpaRepository<User, UUID>`:
1. **Inherited CRUD Operations**:
   You instantly inherit dozens of database operations without writing a single line of code:
   - `save(User user)` $\rightarrow$ `INSERT` or `UPDATE`
   - `findById(UUID id)` $\rightarrow$ `SELECT * FROM users WHERE id = ?`
   - `findAll()` $\rightarrow$ `SELECT * FROM users`
   - `deleteById(UUID id)` $\rightarrow$ `DELETE FROM users WHERE id = ?`
   - `count()` $\rightarrow$ `SELECT COUNT(*) FROM users`
2. **Derived Query Methods**:
   When you write custom method signatures, Spring Data JPA parses the method name using keywords:
   - `findByUsername(String username)`:
     Parsed as: `find` + `By` + `Username` $\rightarrow$ `SELECT u FROM User u WHERE u.username = :username`
   - `findByEmail(String email)`:
     Parsed as: `find` + `By` + `Email` $\rightarrow$ `SELECT u FROM User u WHERE u.email = :email`
   - `existsByUsername(String username)`:
     Parsed as: `exists` + `By` + `Username` $\rightarrow$ `SELECT COUNT(u) > 0 FROM User u WHERE u.username = :username`
     (Used during registration to reject duplicate usernames without loading the entire entity into memory!)
   - `existsByEmail(String email)`:
     (Rejects duplicate email addresses during registration).

---

### 3. Why `Optional<User>`?

In Java, if a query returns `null`, calling `user.getPassword()` results in the infamous `NullPointerException`.
By returning `Optional<User>`:
- The return type explicitly signals to the calling code: *"A user with this username might exist, or might NOT exist."*
- Caller code is forced to handle the missing case cleanly using functional methods like:
  ```java
  userRepository.findByUsername(username)
      .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));
  ```
This makes our authentication pipelines robust and null-safe.

---

## 📁 File 26: `filevault/src/main/java/com/filevault/modules/user/repository/UserRepository.java`

### What is this file?
A Spring Data JPA repository interface extending `JpaRepository<User, UUID>`. It manages all database query operations for the `users` table, providing derived query methods for credential authentication and registration uniqueness checks.

### Line-by-Line Breakdown:

#### Interface Declaration:
- `@Repository`: Optional in modern Spring Data, but added for explicit semantic clarity and exception translation.
- `public interface UserRepository extends JpaRepository<User, UUID>`:
  - `User`: The JPA entity type managed by this repository.
  - `UUID`: The type of the entity's primary key (`@Id`).

#### Query Methods:
1. **`Optional<User> findByUsername(String username)`**:
   - Queries the database for a user matching the unique username.
   - Used by `CustomUserDetailsService` and `AuthService` during user login and token generation.
2. **`Optional<User> findByEmail(String email)`**:
   - Queries the database for a user matching the unique email address.
   - Used for account lookup, invitations, and recovery.
3. **`boolean existsByUsername(String username)`**:
   - Executes an optimized count query to check if a username is already taken during registration.
4. **`boolean existsByEmail(String email)`**:
   - Executes an optimized count query to prevent duplicate email registrations.
