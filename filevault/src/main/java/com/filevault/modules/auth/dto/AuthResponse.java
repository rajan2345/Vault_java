package com.filevault.modules.auth.dto;

import com.filevault.modules.user.dto.UserProfileResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * Data Transfer Object (DTO) returned upon successful user authentication or
 * registration.
 *
 * <p>
 * Encapsulates the cryptographically signed JSON Web Token (JWT) required to
 * authorize
 * subsequent stateless HTTP requests, along with token metadata and sanitized
 * user profile details.
 *
 * <p>
 * JSON structure conforms to RFC 6750 Bearer token conventions:
 * <ul>
 * <li>{@code accessToken}: raw compact HMAC-SHA256 signed JWT string.</li>
 * <li>{@code tokenType}: authorization scheme identifier (standard:
 * {@code "Bearer"}).</li>
 * <li>{@code expiresIn}: lifespan of the token in seconds.</li>
 * <li>{@code user}: embedded {@link UserProfileResponse} carrying user identity
 * and quota metrics.</li>
 * </ul>
 */
@Getter
@Builder
@AllArgsConstructor
public class AuthResponse {

    /** Standard authorization scheme name per RFC 6750 specification. */
    private static final String DEFAULT_TOKEN_TYPE = "Bearer";

    /** The cryptographically signed JSON Web Token (JWT) string. */
    private final String accessToken;

    /** The HTTP authorization scheme name (always {@code "Bearer"}). */
    @Builder.Default
    private final String tokenType = DEFAULT_TOKEN_TYPE;

    /** Token lifespan in seconds from issuance before expiration. */
    private final Long expiresIn;

    /**
     * Sanitized account profile and storage quota metrics for the authenticated
     * user.
     */
    private final UserProfileResponse user;

    /**
     * Static factory method constructing an {@link AuthResponse} with default
     * Bearer token type.
     *
     * @param accessToken the generated JWT token string
     * @param expiresIn   the token validity duration in seconds
     * @param user        the user profile metadata
     * @return a populated {@link AuthResponse} instance
     */
    public static AuthResponse of(String accessToken, long expiresIn, UserProfileResponse user) {
        return AuthResponse.builder()
                .accessToken(accessToken)
                .tokenType(DEFAULT_TOKEN_TYPE)
                .expiresIn(expiresIn)
                .user(user)
                .build();
    }
}