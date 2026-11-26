package com.filevault.modules.auth.controller;

import com.filevault.common.dto.ApiResponse;
import com.filevault.modules.auth.dto.AuthResponse;
import com.filevault.modules.auth.dto.LoginRequest;
import com.filevault.modules.auth.dto.RegisterRequest;
import com.filevault.modules.auth.service.AuthService;
import com.filevault.modules.user.dto.UserProfileResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing endpoints for user registration, authentication, and
 * profile retrieval.
 *
 * <p>
 * Acts as the public HTTP entry point for the authentication subsystem:
 * <ul>
 * <li>{@code POST /api/v1/auth/register}: creates a new user account and
 * returns a JWT token.</li>
 * <li>{@code POST /api/v1/auth/login}: verifies credentials and returns a fresh
 * JWT token.</li>
 * <li>{@code GET /api/v1/auth/me}: retrieves account metadata and storage
 * quotas for the caller.</li>
 * </ul>
 *
 * <p>
 * All responses are wrapped in the uniform {@link ApiResponse} generic
 * envelope.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Endpoints for user registration, login authentication, and profile retrieval")
public class AuthController {

    /**
     * Business service managing user lifecycle, BCrypt hashing, and JWT issuance.
     */
    private final AuthService authService;

    /**
     * Registers a new user account and issues an initial JWT authorization session.
     *
     * @param request the validated registration payload containing username, email,
     *                and password
     * @return a {@link ResponseEntity} carrying HTTP 201 Created and the
     *         {@link AuthResponse} envelope
     */
    @PostMapping("/register")
    @Operation(summary = "Register a new user account", description = "Creates a new user record with default 10 MB storage quota and issues an initial JWT access token.")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request) {
        log.info("Received HTTP POST /api/v1/auth/register for username: '{}'", request.getUsername());
        AuthResponse response = authService.register(request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(
                        ApiResponse.<AuthResponse>builder()
                                .success(true)
                                .message("User Registered successfully")
                                .data(response)
                                .build());
    }

    /**
     * Authenticates an existing user's credentials and issues a fresh JWT
     * authorization token.
     *
     * @param request the validated login payload containing username and password
     * @return a {@link ResponseEntity} carrying HTTP 200 OK and the
     *         {@link AuthResponse} envelope
     */
    @PostMapping("/login")
    @Operation(summary = "Authenticate user credentials", description = "Verifies username and password via Spring Security and returns a cryptographically signed JWT token.")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request) {
        log.info("Received HTTP POST /api/v1/auth/login for username: '{}'", request.getUsername());
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(
                ApiResponse.<AuthResponse>builder()
                        .success(true)
                        .message("Authentication successful")
                        .data(response)
                        .build());
    }

    /**
     * Retrieves account profile metadata and storage quota usage for the currently
     * authenticated user.
     *
     * @param authentication the active Spring Security principal injected from the
     *                       JWT security context
     * @return a {@link ResponseEntity} carrying HTTP 200 OK and the
     *         {@link UserProfileResponse} envelope
     */
    @GetMapping("/me")
    @Operation(summary = "Get current user profile", description = "Returns identity details and storage quota consumption for the authenticated user.", security = @SecurityRequirement(name = "BearerAuth"))
    public ResponseEntity<ApiResponse<UserProfileResponse>> getCurrentUser(Authentication authentication) {
        log.info("Received HTTP GET /api/v1/auth/me for principal: '{}'", authentication.getName());
        UserProfileResponse profile = authService.getCurrentUserProfile(authentication.getName());
        return ResponseEntity.ok(
                ApiResponse.<UserProfileResponse>builder()
                        .success(true)
                        .message("Current user profile retrieved successfully")
                        .data(profile)
                        .build());
    }
}
