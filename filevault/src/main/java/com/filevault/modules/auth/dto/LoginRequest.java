package com.filevault.modules.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Data Transfer Object (DTO) capturing user login credentials.
 *
 * <p>
 * Transferred in the HTTP request body of {@code POST /api/v1/auth/login}.
 * Validated via {@code jakarta.validation} constraints before invocation of
 * Spring Security's authentication manager.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoginRequest {

    /**
     * The unique account username.
     * Cannot be null, blank, or composed solely of whitespace.
     */
    @NotBlank(message = "Username is required")
    private String username;

    /**
     * The raw plaintext password submitted for verification.
     * Cannot be null, blank, or composed solely of whitespace.
     */
    @NotBlank(message = "Password is required")
    private String password;
}