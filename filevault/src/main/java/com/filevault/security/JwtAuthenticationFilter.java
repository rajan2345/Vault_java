package com.filevault.security;

import jakarta.annotation.Nonnull;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * HTTP filter that intercepts incoming requests to extract and validate JWT
 * Bearer tokens.
 *
 * <p>
 * Extends {@link OncePerRequestFilter} to guarantee single execution per
 * request dispatch.
 * When a valid JWT token is found in the {@code Authorization} header:
 * <ul>
 * <li>Extracts the subject username from the token.</li>
 * <li>Loads the corresponding {@link UserDetails} principal.</li>
 * <li>Creates a {@link UsernamePasswordAuthenticationToken} populated with user
 * authorities.</li>
 * <li>Binds the authentication to Spring's {@link SecurityContextHolder}.</li>
 * </ul>
 *
 * <p>
 * If the token is missing or invalid, the request proceeds unauthenticated down
 * the filter
 * chain, where subsequent security matchers (in {@code SecurityConfig}) will
 * accept or deny it.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** Standard HTTP Authorization header name. */
    private static final String AUTHORIZATION_HEADER = "Authorization";

    /** Bearer token prefix per RFC 6750 specification. */
    private static final String BEARER_PREFIX = "Bearer ";

    /** Provider utility for cryptographic parsing and validation of JWTs. */
    private final JwtTokenProvider tokenProvider;

    /** Service used to load user account principals and authorities. */
    private final UserDetailsService userDetailsService;

    /**
     * Inspects the incoming request, processes the JWT Bearer token if present,
     * and continues the filter chain execution.
     *
     * @param request     the current HTTP servlet request
     * @param response    the current HTTP servlet response
     * @param filterChain the servlet filter chain
     * @throws ServletException if a servlet processing error occurs
     * @throws IOException      if an I/O error occurs during request processing
     */
    @Override
    protected void doFilterInternal(
            @Nonnull HttpServletRequest request,
            @Nonnull HttpServletResponse response,
            @Nonnull FilterChain filterChain) throws ServletException, IOException {

        try {
            String jwt = getJwtFromRequest(request);

            if (StringUtils.hasText(jwt) && tokenProvider.validateToken(jwt)) {
                String username = tokenProvider.getUsernameFromToken(jwt);
                UserDetails userDetails = userDetailsService.loadUserByUsername(username);

                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                        userDetails,
                        null,
                        userDetails.getAuthorities());

                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);

                log.debug("Successfully authenticated user [{}] via JWT for URI [{}]", username,
                        request.getRequestURI());
            }
        } catch (Exception ex) {
            log.error("Could not set user authentication in security context: {}", ex.getMessage());
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Extracts the raw JWT token from the HTTP {@code Authorization} header.
     *
     * @param request the incoming HTTP request
     * @return the token string without the "Bearer " prefix, or {@code null} if
     *         missing/invalid
     */
    private String getJwtFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader(AUTHORIZATION_HEADER);
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith(BEARER_PREFIX)) {
            return bearerToken.substring(BEARER_PREFIX.length());
        }
        return null;
    }
}