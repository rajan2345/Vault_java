# C03: Bucket4j Token-Bucket Rate Limiting Filter

> **Course Type**: Core
> **Navigation**: [Back to Study Guide](../filevault/guide.md) | Prerequisites: None | Next: [C04 Stateless JWT & Share Access](./C04-stateless-jwt-rbac.md)
> **Maps To**: B3 | [Q4 in Interview Q&A](../filevault/interview-qa.md#q4-why-place-ratelimitfilter-after-jwtauthenticationfilter)

---

## Lesson Focus
Understand how `RateLimitFilter` enforces per-user and per-IP token-bucket throttling inside Spring Security's filter chain, why filter ordering matters, and how RFC 6585 (`429`) + RFC 7807 JSON responses work.

---

## Call Chain & Responsibilities

```text
HTTP Request
  ├── 1. JwtAuthenticationFilter (populates SecurityContextHolder if Bearer JWT valid)
  └── 2. RateLimitFilter.doFilterInternal()
        ├── shouldNotFilter() -> bypasses /swagger-ui, /v3/api-docs, /api-docs, /actuator
        ├── resolveClientKey() -> "user:<username>" if authenticated else "ip:<X-Forwarded-For|remoteAddr>"
        └── rateLimitService.tryConsume(clientKey)
              ├── probe.isConsumed() == true  -> filterChain.doFilter(request, response)
              └── probe.isConsumed() == false -> 429 Too Many Requests + Retry-After + ErrorResponse JSON
```

---

## Source Code Walkthrough

1. **Filter Chain Registration Order** — `filevault/src/main/java/com/filevault/config/SecurityConfig.java` (`L121–L125`):
   - `.addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)`
   - `.addFilterAfter(rateLimitFilter, JwtAuthenticationFilter.class)`
   - Placing `RateLimitFilter` immediately *after* `JwtAuthenticationFilter` ensures `SecurityContextHolder.getContext().getAuthentication()` already holds the authenticated user!
2. **Static Asset Bypass (`shouldNotFilter`)** — `filevault/src/main/java/com/filevault/ratelimit/RateLimitFilter.java` (`L83–L89`):
   - Skips `/swagger-ui`, `/v3/api-docs`, `/api-docs`, and `/actuator` so parallel browser CSS/JS/spec fetches don't exhaust a low token capacity (documented as `ERR-006` in `ERROR_TRACKER.md`).
3. **Client Identity & `429` Response** — `RateLimitFilter.java` (`L102–L189`):
   - `resolveClientKey` (`L128–L136`) prefers `"user:" + auth.getName()` and falls back to `"ip:" + getClientIpAddress(request)` (checking `X-Forwarded-For` first).
   - Uses Jackson 3 `tools.jackson.databind.ObjectMapper` (`L3`, fixed in `ERR-005` for Spring Boot 4) to write `ErrorResponse` directly to `response.getWriter()` because exceptions inside servlet filters happen *before* `@RestControllerAdvice`.
4. **Token Bucket Cache** — `filevault/src/main/java/com/filevault/ratelimit/RateLimitService.java` (`L49–L125`):
   - `ConcurrentHashMap<String, Bucket>` creates buckets lazily via `computeIfAbsent` using `Bandwidth.builder().capacity(...).refillGreedy(...)`.

---

## Mechanisms, Trade-Offs & Boundaries

> **Interactive Visual**: Open [C03 Interactive Explainer: Filter Chain & Token Bucket](./topics/C03-bucket4j-rate-limiting.html) in your browser to simulate bursts for authenticated users vs shared-NAT anonymous IPs, inspect `Retry-After`, and see why `JwtAuthenticationFilter` must run first.

- **Why Token Bucket over Fixed Window?**: Fixed windows suffer from boundary spikes (e.g., 2 requests at `00:59.9` and 2 at `01:00.1`). Token buckets smooth bursts naturally.
- **Boundary — Single-node memory**: `ConcurrentHashMap<String, Bucket>` is in-memory on one JVM and never evicts old IP keys. Scaling to multiple instances or high IP churn requires Redis-backed Bucket4j (`ProxyManager`) with TTL eviction.

---

## What You Must Understand
- Why `RateLimitFilter` runs **after** `JwtAuthenticationFilter` but **before** Spring MVC (`DispatcherServlet`).
- Why filter-level errors must be serialized manually with `ObjectMapper` instead of relying on `GlobalExceptionHandler` (`@RestControllerAdvice`).

## What You Must Remember
- Key format: `"user:<username>"` (authenticated) vs `"ip:<addr>"` (anonymous).
- Response on limit: HTTP `429`, `Retry-After` header (seconds), and `ErrorResponse` JSON.
- **Interview Q&A**: Review [Q4](../filevault/interview-qa.md#q4-why-place-ratelimitfilter-after-jwtauthenticationfilter).
