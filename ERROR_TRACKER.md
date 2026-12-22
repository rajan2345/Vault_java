# Project Error & Troubleshooting Tracker

This document records technical issues, errors, environmental collisions, and bugs encountered during the development of the **Secure File Vault**, along with root cause analyses and production solutions.

---

## 🛠️ Error Log Index

| ID | Phase / Step | Error Summary | Status |
| :--- | :--- | :--- | :--- |
| **ERR-001** | Phase 1 / Step 2 | Docker port binding collision: `address already in use (5432)` | **RESOLVED** |
| **ERR-002** | Phase 1 / Step 3 | Shell error: `fish: Unknown command: ./mvnw` | **RESOLVED** |
| **ERR-003** | Phase 1 / Step 4 | Maven error: `No plugin found for prefix 'flywaydb'` | **RESOLVED** |
| **ERR-004** | Phase 3 / Step 21 | Spring Security 7.x: `DaoAuthenticationProvider()` no-arg constructor and `setUserDetailsService()` undefined | **RESOLVED** |
| **ERR-005** | Boot / Step 23 | Spring Boot 4.1.2: `No qualifying bean of type 'com.fasterxml.jackson.databind.ObjectMapper'` in `RateLimitFilter` | **RESOLVED** |
| **ERR-006** | Boot / Testing | Swagger UI white screen: `RateLimitFilter` blocking `/swagger-ui/**` CSS/JS assets with 429 & `/api-docs` path mismatch | **FIX PROVIDED** |

---

## Detailed Incident Reports

### [ERR-001] Docker PostgreSQL Port 5432 Collision

- **Date**: 2026-11-02
- **Component**: Docker Compose (`docker-compose.yml`) / PostgreSQL 16
- **Symptom**:
  When executing `docker compose up -d`, Docker failed with the following error:
  ```text
  Error response from daemon: failed to set up container networking: driver failed programming external connectivity on endpoint filevault-postgres: failed to bind host port 0.0.0.0:5432/tcp: address already in use
  ```
- **Root Cause**:
  Port `5432` is the standard TCP port for PostgreSQL. A native PostgreSQL service was already installed and actively running on the Linux host via systemd, holding the socket `0.0.0.0:5432`.
- **Diagnostic Steps**:
  1. Inspect processes using port 5432:
     ```bash
     ss -tulpn | grep 5432
     # or
     sudo lsof -i :5432
     ```
- **Resolution**:
  Stopped the conflicting host PostgreSQL daemon to release port 5432 for the containerized database:
  ```bash
  sudo systemctl stop postgresql
  ```
  Re-ran container deployment:
  ```bash
  docker compose up -d
  docker compose ps
  ```
  Container successfully started with status `Up (healthy)`.
- **Recurrence & Permanent Fix (2026-12-01)**:
  - **Why it returned**: The host `postgresql` systemd service was enabled on boot, so rebooting the machine automatically restarted native PostgreSQL on port `5432`.
  - **Permanent Fix**: Stop it now AND disable it from auto-starting on future reboots:
    ```bash
    sudo systemctl stop postgresql
    sudo systemctl disable postgresql
    ```
    *(Then run `docker compose up -d`.)*
- **Key Takeaway / Production Best Practice**:
  In containerized microservice architectures, avoid running databases directly on development host daemons. Prefer Docker Compose to ensure clean isolation, predictable database configurations, and zero host contamination.

---

### [ERR-002] Shell Error: `fish: Unknown command: ./mvnw`

- **Date**: 2026-11-03
- **Component**: Maven Wrapper (`mvnw`) / Terminal Shell
- **Symptom**:
  When attempting to compile via `./mvnw clean compile -DskipTests`, the shell failed with:
  ```text
  fish: Unknown command: ./mvnw
  ```
- **Root Cause**:
  The working directory in the terminal was `/home/rzn/Projects/filevault_java` (the repository root). The Maven wrapper executable (`mvnw`) and `pom.xml` reside inside the `/home/rzn/Projects/filevault_java/filevault` subfolder.
- **Resolution**:
  Navigate into the `filevault` directory before invoking the wrapper:
  ```bash
  cd filevault
  ./mvnw clean compile -DskipTests
  ```
  Or invoke it directly via path:
  ```bash
  ./filevault/mvnw -f filevault/pom.xml clean compile -DskipTests
  ```
- **Key Takeaway / Production Best Practice**:
  In multi-module or subfolder project structures, CLI build tools must be invoked from the specific directory containing the build descriptor (`pom.xml`) or explicitly referenced via flags (`-f`).

---

### [ERR-003] Maven Error: `No plugin found for prefix 'flywaydb'`

- **Date**: 2026-11-04
- **Component**: Maven Build Engine / Flyway Migration
- **Symptom**:
  Executing a command with prefix `flywaydb` (e.g. `./mvnw flywaydb:migrate`) failed with:
  ```text
  No plugin found for prefix 'flywaydb' in the current project and in the plugin groups 
  [org.springframework.boot, org.flywaydb, org.apache.maven.plugins, ...]
  ```
- **Root Cause**:
  1. **Prefix Mismatch**: In Maven, plugin prefixes are mapped to plugin artifact names. The prefix for Flyway is `flyway`, not `flywaydb`.
  2. **Architectural Design (Spring Boot Managed Flyway)**: In a Spring Boot application, `spring-boot-starter-flyway` is a runtime dependency, not a Maven build plugin. Flyway migrations are designed to run automatically on application startup, rather than requiring manual Maven CLI invocations.
- **Resolution**:
  - Run the application directly:
    ```bash
    cd filevault
    ./mvnw spring-boot:run
    ```
    Spring Boot automatically discovers `V1__initial_schema.sql` in `db/migration`, applies the migration to PostgreSQL, creates the `flyway_schema_history` table, and boots cleanly.
- **Key Takeaway / Production Best Practice**:
  In Spring Boot, avoid configuring redundant standalone Maven migration plugins. Leverage Spring Boot's built-in Flyway autoconfiguration, which binds directly to `application.yaml` datasource credentials and manages migrations automatically at boot.

---

### [ERR-004] Spring Security 7.x: `DaoAuthenticationProvider()` Constructor Modernization

- **Date**: 2026-11-18
- **Component**: Spring Security 7.1.2 (`spring-security-core-7.1.2.jar`) / `SecurityConfig.java`
- **Symptom**:
  In `SecurityConfig.java`, instantiating `DaoAuthenticationProvider` caused two compiler errors:
  ```text
  1. The constructor DaoAuthenticationProvider() is undefined
  2. The method setUserDetailsService(CustomUserDetailsService) is undefined for the type DaoAuthenticationProvider
  ```
- **Root Cause**:
  In Spring Security 5 and 6, `DaoAuthenticationProvider` allowed a no-args constructor and setter injection (`setUserDetailsService`).
  Starting in Spring Security 7 (bundled with Spring Boot 4.x), the framework team enforced immutability and required-dependency validation via constructor injection. The no-arg constructor and `setUserDetailsService()` setter were completely removed. A `UserDetailsService` must now be passed directly into the constructor:
  `public DaoAuthenticationProvider(UserDetailsService userDetailsService)`.
- **Diagnostic Steps**:
  Inspected the compiled bytecode of `spring-security-core-7.1.2.jar` via `javap`:
  ```text
  public org.springframework.security.authentication.dao.DaoAuthenticationProvider(org.springframework.security.core.userdetails.UserDetailsService);
  public void setPasswordEncoder(org.springframework.security.crypto.password.PasswordEncoder);
  ```
- **Resolution**:
  Updated the `@Bean` method in `SecurityConfig.java` to pass `userDetailsService` into the constructor directly:
  ```java
  @Bean
  public AuthenticationProvider authenticationProvider() {
      DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider(userDetailsService);
      authProvider.setPasswordEncoder(passwordEncoder());
      return authProvider;
  }
  ```
- **Key Takeaway / Production Best Practice**:
  Modern Spring Security (version 7+) heavily favors constructor-based dependency injection over mutable JavaBean setters. When a dependency is strictly mandatory for a component to function (a `DaoAuthenticationProvider` cannot authenticate without a `UserDetailsService`), modern APIs enforce it at compile time through required constructor parameters.

---

### [ERR-005] Spring Boot 4.x: `No qualifying bean of type 'com.fasterxml.jackson.databind.ObjectMapper'`

- **Date**: 2026-12-01
- **Component**: Spring Boot 4.1.2 / Jackson 3 / `RateLimitFilter.java`
- **Symptom**:
  Application startup failed when creating `rateLimitFilter`:
  ```text
  Parameter 1 of constructor in com.filevault.ratelimit.RateLimitFilter required a bean of type 'com.fasterxml.jackson.databind.ObjectMapper' that could not be found.
  ```
- **Root Cause**:
  Spring Boot 4.x upgraded from **Jackson 2** (`com.fasterxml.jackson.databind.ObjectMapper`) to **Jackson 3** (`tools.jackson.databind.ObjectMapper`). Spring Boot 4's auto-configuration creates a `tools.jackson.databind.ObjectMapper` bean in the `ApplicationContext`, **not** a Jackson 2 `com.fasterxml.jackson.databind.ObjectMapper` bean (which was only present on the classpath transitively via `jjwt-jackson`).
- **Resolution**:
  Update line 3 in `RateLimitFilter.java` to import Jackson 3's `ObjectMapper`:
  ```java
  import tools.jackson.databind.ObjectMapper;
  ```
- **Key Takeaway / Production Best Practice**:
  When upgrading to Spring Boot 4.x, check package migrations for Jackson 3 (`tools.jackson.*` replaces `com.fasterxml.jackson.*` for Spring-managed JSON beans).

---

### [ERR-006] Swagger UI White Screen (`429 Rate Limit` on Static Assets & `/api-docs` Mismatch)

- **Date**: 2026-12-01
- **Component**: `RateLimitFilter.java`, `application.yaml`, `SecurityConfig.java`
- **Symptom**:
  Opening `http://localhost:8080/swagger-ui.html` in a browser rendered a blank white screen and logged multiple `429` warnings:
  ```text
  Rate limit violated by [ip:0:0:0:0:0:0:0:1]. Path: [/swagger-ui/swagger-ui.css]. Retry-After: [1]s
  Rate limit violated by [ip:0:0:0:0:0:0:0:1]. Path: [/swagger-ui/swagger-ui-bundle.js]. Retry-After: [1]s
  ```
- **Root Cause**:
  1. Loading Swagger UI in a browser fires ~8 parallel HTTP requests in the same millisecond to download HTML, CSS, JS bundles, and favicons. Because `RateLimitFilter` had a 2 req/sec limit and applied to all paths, requests 3–8 were blocked with `429 Too Many Requests`, leaving the page blank.
  2. `application.yaml` configured `springdoc.api-docs.path: /api-docs`, whereas `SecurityConfig.java` permitted `/v3/api-docs/**`.
- **Resolution**:
  1. Override `shouldNotFilter(HttpServletRequest)` in `RateLimitFilter.java` to skip rate limiting for `/swagger-ui`, `/v3/api-docs`, `/api-docs`, and `/actuator`.
  2. Update `springdoc.api-docs.path` in `application.yaml` to `/v3/api-docs` to match `SecurityConfig.java`.
- **Key Takeaway / Production Best Practice**:
  Always exempt static documentation assets (`/swagger-ui/**`, `/v3/api-docs/**`) and health probes (`/actuator/**`) from API rate limiters using `OncePerRequestFilter.shouldNotFilter(...)`.

---

### [ERR-007] Empty-Body `403 Forbidden` (`Content-Length: 0`) on Empty/Unset JWT & Spring Security's Default EntryPoint

- **Date**: 2026-12-16
- **Component**: `SecurityConfig.java`, `JwtAuthenticationFilter.java`, CLI Testing (`curl`)
- **Symptom**:
  - `curl` requests sent `Authorization: Bearer ` (with an empty `$ALICE_TOKEN` / `$BOB_TOKEN`, `len=0`) after an earlier login ran while Spring Boot was down (`HTTP 000`).
  - Both `POST /api/v1/shares/` and `GET /api/v1/shares//preview` returned **`HTTP/1.1 403`** with **`Content-Length: 0`** (empty body, so `| jq` printed nothing!).
- **Root Cause & Nuances (Great SDE-1 Interview Topic!)**:
  1. **Shell Variable Trap**: `set TOKEN (curl ... | jq -r '.data.accessToken')` sets `TOKEN` to an **empty string** when `localhost:8080` is down (`000`), or to `"null"` (`len=4`) when login returns `400`/`401` JSON!
  2. **Why `403 Forbidden` with `Content-Length: 0` instead of `401 Unauthorized` JSON?**
     - In `JwtAuthenticationFilter`, when `jwt` is blank/missing, `SecurityContextHolder` stays empty and the request continues down the filter chain.
     - In `SecurityConfig`, `.anyRequest().authenticated()` rejects the anonymous request. Because no custom `AuthenticationEntryPoint` is registered yet, Spring Security defaults to **`Http403ForbiddenEntryPoint`**, which writes **`403`** with an **empty body** (bypassing `@RestControllerAdvice` `GlobalExceptionHandler` since it happens in the filter chain!).
- **Resolution**:
  1. Always verify Spring Boot is running (`curl -i` on `/actuator/health` or `/login`) and check `string length "$ALICE_TOKEN"` (> 100 chars) before running downstream `curl` tests.
  2. *(Production Improvement)*: Register a custom `AuthenticationEntryPoint` in `SecurityConfig` (`exceptionHandling(ex -> ex.authenticationEntryPoint(...))`) to return **HTTP `401 Unauthorized`** with a structured JSON `ErrorResponse` body whenever a token is missing/expired.
- **Key Takeaway**:
  Filter-chain security rejections bypass `@RestControllerAdvice`. Using `curl -i` (headers + body) instead of `-o /dev/null` or `| jq` immediately exposes silent `403`s with `Content-Length: 0`.

---

### [ERR-008] Maven `DependencyResolutionException` on `bucket4j_jdk17-lettuce:8.10.1` (Module Split + `.lastUpdated` Cache)

- **Date**: 2026-12-19
- **Component**: `filevault/pom.xml`
- **Symptom**:
  Running `./mvnw test-compile` failed with:
  ```text
  Could not resolve dependencies for project com.filevault:filevault:jar:0.0.1-SNAPSHOT
  com.bucket4j:bucket4j_jdk17-lettuce:jar:8.10.1 was not found in https://repo.maven.apache.org/maven2
  This failure was cached in the local repository and resolution is not reattempted until the update interval of central has elapsed
  ```
- **Root Cause**:
  1. **Patch-Release Module Availability**: Bucket4j patch release `8.10.1` published `bucket4j-core`, **but** did not publish `bucket4j_jdk17-lettuce` on Maven Central (split/modular Redis driver artifacts are published consistently in full releases like `8.14.0+` / `8.23.0`).
  2. **Maven Negative Cache**: Once Maven fails to find an artifact, it writes a `.lastUpdated` marker in `~/.m2/repository` and refuses to re-query Maven Central until `-U` (force update) is passed or a new version is specified.
- **Resolution**:
  1. Updated `bucket4j_jdk17-lettuce` in `filevault/pom.xml` to **`8.23.0`** (full release publishing `bucket4j_jdk17-core`, `bucket4j_jdk17-redis-common`, and `bucket4j_jdk17-lettuce` together on Maven Central, while `spring-boot-starter-data-redis` provides `lettuce-core`).
  2. Ran `./mvnw test-compile` cleanly (`BUILD SUCCESS`).
- **Key Takeaway**:
  Not every patch release of a multi-module library publishes every submodule to Maven Central; check Maven Central for the latest full release (`8.23.0`) and use `mvn -U` to bypass `~/.m2` `.lastUpdated` negative caching.

---

### [ERR-009] `NoSuchBeanDefinitionException: No qualifying bean of type 'CacheManager'` With `@EnableCaching` in Spring Boot 4

- **Date**: 2026-12-19
- **Component**: `RedisConfig.java`, `pom.xml`
- **Symptom**:
  Application failed to start after adding `@EnableCaching` and `RedisCacheConfiguration`:
  ```text
  NoSuchBeanDefinitionException: No qualifying bean of type 'org.springframework.cache.CacheManager' available:
  no CacheResolver specified - register a CacheManager bean or remove the @EnableCaching annotation
  ```
- **Root Cause**:
  In Spring Boot 4's modularized starters, `spring-boot-starter-data-redis` does not pull in `spring-boot-starter-cache` auto-configuration (`CacheAutoConfiguration`), so defining `RedisCacheConfiguration` alone does not auto-register a `RedisCacheManager` bean.
- **Resolution**:
  Explicitly declare a `CacheManager` (`RedisCacheManager`) `@Bean` inside `RedisConfig.java` wired with Spring Boot's `RedisConnectionFactory` and our `RedisCacheConfiguration`:
  ```java
  @Bean
  public CacheManager cacheManager(
          RedisConnectionFactory connectionFactory,
          RedisCacheConfiguration cacheConfiguration) {
      return RedisCacheManager.builder(connectionFactory)
              .cacheDefaults(cacheConfiguration)
              .build();
  }
  ```
- **Key Takeaway**:
  `@EnableCaching` activates `@Cacheable`/`@CacheEvict` AOP interception, which strictly requires a `CacheManager` bean (`RedisCacheManager`) in the `ApplicationContext`.




