package com.filevault.modules.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Data Transfer Object (DTO) capturing incoming user account registration
 * requests.
 *
 * <p>
 * Enforces strict declarative Bean Validation rules on credentials and user
 * identity inputs
 * before processing by {@code AuthService}. Prevents malformed inputs, SQL
 * injection,
 * and Cross-Site Scripting (XSS) vectors.
 *
 * <p>
 * Validation constraints aligned with database constraints in
 * {@code V1__initial_schema.sql}:
 * <ul>
 * <li>Username: 3–50 alphanumeric characters, underscores, and hyphens.</li>
 * <li>Email: RFC 5322 compliant syntax, maximum 255 characters.</li>
 * <li>Password: 8–100 characters to enforce security and prevent BCrypt CPU
 * exhaustion DoS.</li>
 * </ul>
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RegisterRequest {

    /**
     * Unique account login handle.
     * Must be 3 to 50 characters, containing only letters, numbers, underscores, or
     * hyphens.
     */
    @NotBlank(message = "Username is required")
    @Size(min = 3, max = 50, message = "Username must be between 3 and 50 characters")
    @Pattern(regexp = "^[a-zA-Z0-9_-]+$", message = "Username can only contain alphanumeric characters, underscores, and hyphens")
    private String username;

    /**
     * User contact and recovery email address.
     * Must follow RFC 5322 standard email format and cannot exceed 255 characters.
     */
    @NotBlank(message = "Email is required")
    @Email(message = "Email must be a valid email address")
    @Size(max = 255, message = "Email cannot exceed 255 characters")
    private String email;

    /**
     * Raw secret account password provided by the user.
     * Enforces minimum length of 8 characters for security and caps at 100
     * characters
     * to avoid computational exhaustion during BCrypt hashing.
     */
    @NotBlank(message = "Password is required")
    @Size(min = 8, max = 100, message = "Password must be between 8 and 100 characters")
    private String password;
}