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


