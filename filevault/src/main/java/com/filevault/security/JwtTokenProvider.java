package com.filevault.security;

import com.filevault.config.StorageProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SecurityException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.stream.Collectors;

/**
 * Utility component responsible for generating, signing, parsing, and
 * validating
 * JSON Web Tokens (JWT) for stateless authentication.
 *
 * <p>
 * Uses the HMAC-SHA256 cryptographic signing algorithm powered by the modern
 * JJWT 0.12 API.
 * Reads the signing secret and token validity duration from
 * {@link StorageProperties}.
 */
@Slf4j
@Component
public class JwtTokenProvider {

    /**
     * Cryptographic HMAC-SHA256 secret key used for signing and verifying tokens.
     */
    private final SecretKey secretKey;

    /**
     * Token validity duration in milliseconds (default: 86,400,000 ms = 24 hours).
     */
    private final long expirationMs;

    /**
     * Initializes the JWT token provider using injected application settings.
     *
     * @param storageProperties type-safe application properties containing JWT
     *                          configuration
     */
    public JwtTokenProvider(StorageProperties storageProperties) {
        String secret = storageProperties.getJwt().getSecret();
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = storageProperties.getJwt().getExpirationMs();
        log.info("Initialized JwtTokenProvider with HMAC-SHA256 key (expiration: {} ms).", expirationMs);
    }

    /**
     * Generates a signed JWT token from an authenticated Spring Security principal.
     *
     * @param authentication the active Spring Security authentication token
     * @return a compact, URL-safe signed JWT string
     */
    public String generateToken(Authentication authentication) {
        String username = authentication.getName();
        String roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.joining(","));
        return generateToken(username, roles);
    }

    /**
     * Generates a signed JWT token containing the username as the subject and role
     * claims.
     *
     * @param username the username or unique user identifier
     * @param role     the assigned security role (e.g., "ROLE_USER", "ROLE_ADMIN")
     * @return a compact, URL-safe signed JWT string
     */
    public String generateToken(String username, String role) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
                .subject(username)
                .claim("role", role)
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(secretKey)
                .compact();
    }

    /**
     * Extracts the subject (username) from a valid JWT token.
     *
     * @param token the signed JWT token string
     * @return the username embedded in the token's subject claim
     */
    public String getUsernameFromToken(String token) {
        return getClaims(token).getSubject();
    }

    /**
     * Parses and returns all claims stored inside the JWT token payload.
     *
     * @param token the signed JWT token string
     * @return the verified {@link Claims} payload
     */
    public Claims getClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Validates the cryptographic integrity, format, and expiration of a JWT token.
     *
     * @param token the candidate JWT token string
     * @return {@code true} if the token is authentic, untampered, and unexpired;
     *         {@code false} otherwise
     */
    public boolean validateToken(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }

        try {
            Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token);
            return true;
        } catch (SecurityException e) {
            log.warn("Invalid JWT cryptographic signature: {}", e.getMessage());
        } catch (MalformedJwtException e) {
            log.warn("Malformed JWT token string: {}", e.getMessage());
        } catch (ExpiredJwtException e) {
            log.warn("Expired JWT token: {}", e.getMessage());
        } catch (UnsupportedJwtException e) {
            log.warn("Unsupported JWT token format: {}", e.getMessage());
        } catch (IllegalArgumentException e) {
            log.warn("Empty or illegal JWT argument: {}", e.getMessage());
        }

        return false;
    }
}