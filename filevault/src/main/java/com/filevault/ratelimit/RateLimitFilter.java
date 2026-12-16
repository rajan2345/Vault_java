package com.filevault.ratelimit;

import tools.jackson.databind.ObjectMapper;
import com.filevault.common.dto.ErrorResponse;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.annotation.Nonnull;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Servlet filter that enforces per-client rate limiting on incoming HTTP
 * requests.
 *
 * <p>
 * Extends {@link OncePerRequestFilter} to guarantee execution once per request
 * dispatch.
 * Resolves the calling client's identity:
 * <ul>
 * <li>If authenticated: keyed by {@code "user:<username>"} from
 * {@link SecurityContextHolder}.</li>
 * <li>If unauthenticated: keyed by {@code "ip:<client_ip>"} derived from
 * {@code X-Forwarded-For}
 * or {@link HttpServletRequest#getRemoteAddr()}.</li>
 * </ul>
 *
 * <p>
 * When a client exceeds their allocated token budget:
 * <ul>
 * <li>Halts the filter chain execution immediately.</li>
 * <li>Responds with HTTP {@code 429 Too Many Requests} (RFC 6585).</li>
 * <li>Sets the {@code Retry-After} HTTP header specifying wait seconds.</li>
 * <li>Serializes an RFC 7807 {@link ErrorResponse} JSON body to the output
 * stream.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

    /**
     * Standard HTTP header for communicating rate limit wait duration in seconds.
     */
    private static final String RETRY_AFTER_HEADER = "Retry-After";

    /**
     * Standard HTTP header carrying client public IP when routed through reverse
     * proxies.
     */
    private static final String X_FORWARDED_FOR_HEADER = "X-Forwarded-For";

    /** Service executing atomic Token Bucket consumption checks. */
    private final RateLimitService rateLimitService;

    /**
     * Jackson JSON serializer for writing RFC 7807 error envelopes to the servlet
     * response.
     */
    private final ObjectMapper objectMapper;

    /**
     * Excludes static Swagger UI documentation assets and Actuator health endpoints
     * from API rate limiting so browser page loads are never blocked by parallel
     * CSS/JS requests.
     *
     * @param request the incoming HTTP request
     * @return {@code true} to bypass rate limiting for this path
     */
    @Override
    protected boolean shouldNotFilter(@Nonnull HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/api-docs")
                || path.startsWith("/actuator")
                || path.equals("/viewer.html");
    }

    /**
     * Inspects the incoming request, applies rate limit checks, and forwards or
     * halts execution.
     *
     * @param request     the current HTTP servlet request
     * @param response    the current HTTP servlet response
     * @param filterChain the servlet filter chain
     * @throws ServletException if a servlet processing error occurs
     * @throws IOException      if an I/O error occurs while reading or writing
     */
    @Override
    protected void doFilterInternal(
            @Nonnull HttpServletRequest request,
            @Nonnull HttpServletResponse response,
            @Nonnull FilterChain filterChain) throws ServletException, IOException {

        String clientKey = resolveClientKey(request);
        ConsumptionProbe probe = rateLimitService.tryConsume(clientKey);

        if (probe.isConsumed()) {
            filterChain.doFilter(request, response);
        } else {
            handleRateLimitExceeded(response, request, probe, clientKey);
        }
    }

    /**
     * Resolves the rate-limiting key for the given request.
     *
     * <p>
     * Prefers the authenticated username if present in the security context;
     * otherwise falls back to the client's remote IP address.
     *
     * @param request the incoming HTTP request
     * @return the resolved identity key prefixed with {@code "user:"} or
     *         {@code "ip:"}
     */
    private String resolveClientKey(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            return "user:" + auth.getName();
        }

        return "ip:" + getClientIpAddress(request);
    }

    /**
     * Extracts the client IP address from the request, inspecting
     * {@code X-Forwarded-For}
     * for reverse proxy configurations before falling back to
     * {@link HttpServletRequest#getRemoteAddr()}.
     *
     * @param request the incoming HTTP request
     * @return the resolved client IP address string
     */
    private String getClientIpAddress(HttpServletRequest request) {
        String xForwardedFor = request.getHeader(X_FORWARDED_FOR_HEADER);
        if (StringUtils.hasText(xForwardedFor)) {
            // Take the first IP if multiple comma-separated proxy hops exist
            return xForwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    /**
     * Rejects the request with an HTTP 429 Too Many Requests response and RFC 7807
     * problem details.
     *
     * @param response  the current HTTP servlet response
     * @param request   the current HTTP servlet request
     * @param probe     the consumption probe containing wait-time diagnostics
     * @param clientKey the client key that violated the rate limit
     * @throws IOException if an error occurs while writing the JSON response
     */
    private void handleRateLimitExceeded(
            HttpServletResponse response,
            HttpServletRequest request,
            ConsumptionProbe probe,
            String clientKey) throws IOException {

        long retryAfterSeconds = Math.max(1, (long) Math.ceil(probe.getNanosToWaitForRefill() / 1_000_000_000.0));

        log.warn("Rate limit violated by [{}]. Path: [{}]. Retry-After: [{}]s",
                clientKey, request.getRequestURI(), retryAfterSeconds);

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(RETRY_AFTER_HEADER, String.valueOf(retryAfterSeconds));

        ErrorResponse errorResponse = ErrorResponse.of(
                HttpStatus.TOO_MANY_REQUESTS,
                "Rate limit exceeded. Too many requests. Please wait " + retryAfterSeconds
                        + " second(s) before retrying.",
                request.getRequestURI());

        objectMapper.writeValue(response.getOutputStream(), errorResponse);
    }
}