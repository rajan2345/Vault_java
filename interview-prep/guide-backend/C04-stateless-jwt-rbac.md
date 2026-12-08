# C04: Stateless JWT Authentication, RBAC & Share Access Control

> **Course Type**: Core
> **Navigation**: [Back to Study Guide](../filevault/guide.md) | Prerequisites: [C03](./C03-bucket4j-rate-limiting.md) | Next: [C05 Dynamic Search & Async Audit](./C05-async-audit-and-search.md)
> **Maps To**: B4 | [Q5 & Q6 in Interview Q&A](../filevault/interview-qa.md#q5-how-does-stateless-jwt-rbac-work-in-securityconfig)

---

## Lesson Focus
Understand how `SecurityConfig` and `JwtAuthenticationFilter` implement stateless Bearer authentication, why `DaoAuthenticationProvider` uses constructor injection in Spring Security 7, and how `ShareService` enforces owner / `PUBLIC` / `READ` / `DOWNLOAD` authorization rules.

---

## Call Chain & Responsibilities

```text
Request with "Authorization: Bearer <jwt>"
  ├── 1. JwtAuthenticationFilter.doFilterInternal()
  │      ├── tokenProvider.validateToken(jwt)
  │      ├── userDetailsService.loadUserByUsername(username)
  │      └── SecurityContextHolder.getContext().setAuthentication(...)
  ├── 2. SecurityFilterChain Authorization Matchers
  │      ├── /api/v1/auth/**, /api/v1/shares/public/** -> permitAll()
  │      ├── /api/v1/admin/** -> hasRole("ADMIN")
  │      └── anyRequest() -> authenticated()
  └── 3. ShareService.downloadSharedFile(requester, fileId)
         ├── isOwner || isPublic -> ALLOW + incrementDownloadCount()
         └── else check FileShare -> SharePermission.DOWNLOAD ? ALLOW : 403 FORBIDDEN
```

---

## Source Code Walkthrough

1. **Stateless Security Configuration** — `filevault/src/main/java/com/filevault/config/SecurityConfig.java` (`L77–L143`):
   - `csrf(AbstractHttpConfigurer::disable)` (`L81`) and `SessionCreationPolicy.STATELESS` (`L87`).
   - Route matchers (`L90–L114`): `/api/v1/auth/**` & `/api/v1/shares/public/**` are public; `/api/v1/admin/**` requires `ROLE_ADMIN`; all others require authentication.
   - `new DaoAuthenticationProvider(userDetailsService)` (`L140`): Spring Security 7+ constructor injection (documented in `ERROR_TRACKER.md` `ERR-004`).
2. **JWT Filter** — `filevault/src/main/java/com/filevault/security/JwtAuthenticationFilter.java` (`L71–L114`):
   - Extracts Bearer token (`L108–L114`), validates signature/expiry, loads `UserDetails`, and sets `UsernamePasswordAuthenticationToken` in `SecurityContextHolder`.
   - Note: exceptions inside `try/catch` (`L94–L96`) leave `SecurityContextHolder` empty so downstream matchers return `401`/`403` cleanly.
3. **Granular Share Gate** — `filevault/src/main/java/com/filevault/modules/share/service/ShareService.java` (`downloadSharedFile`, `L237–L260`):
   - Owner or `FileVisibility.PUBLIC` passes (`L242–L245`).
   - Otherwise fetches `fileShareRepository.findByFileIdAndSharedWithUserId(fileId, requester.getId())` (`L246`).
   - Missing grant $\rightarrow$ `403 FORBIDDEN`. `SharePermission.READ` $\rightarrow$ `403 FORBIDDEN` (*"You only have READ permission; DOWNLOAD is not allowed"*, `L250–L253`).
4. **Revocation Visibility Revert** — `ShareService.java` (`revokeShare`, `L155–L171`):
   - Deletes the share, calls `fileShareRepository.flush()` (`L162`), and if `visibility == SHARED` with `!existsByFileId(fileId)`, reverts visibility back to `PRIVATE` (`L164–L167`).

---

## Mechanisms, Trade-Offs & Boundaries

> **Interactive Visual**: Open [C04 Interactive Explainer: Security & Share Gate](./topics/C04-stateless-jwt-rbac.html) in your browser to test requests across Owner, Bob (`READ`), Bob (`DOWNLOAD`), Stranger, `PUBLIC`, and `ROLE_ADMIN`.

- **Trade-off — Stateless JWT revocation**: Because JWTs aren't stored in a server session table, a stolen access token stays valid until expiration unless paired with short TTLs + refresh tokens or a Redis denylist (`IDEA #10`).
- **Trade-off — `READ` permission gap**: Today `SharePermission.READ` lets Bob see metadata in `/shared-with-me` but blocks `/download`; adding `GET /api/v1/shares/{fileId}/preview` (`IDEA #1`) gives `READ` users safe inline viewing.

---

## What You Must Understand
- Why CSRF is disabled for Bearer-token APIs and what `SessionCreationPolicy.STATELESS` guarantees.
- How ownership checks + explicit `FileShare` lookups prevent IDOR (Insecure Direct Object Reference) vulnerabilities.

## What You Must Remember
- Public routes: `/api/v1/auth/**`, `/api/v1/shares/public/**`, Swagger, `/actuator/**`.
- Admin routes: `/api/v1/admin/**` (`ROLE_ADMIN`).
- `ShareService.downloadSharedFile` blocks `SharePermission.READ` with `403`.
- **Interview Q&A**: Review [Q5 & Q6](../filevault/interview-qa.md#q5-how-does-stateless-jwt-rbac-work-in-securityconfig).
