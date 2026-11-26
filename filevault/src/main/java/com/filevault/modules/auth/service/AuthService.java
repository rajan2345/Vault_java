package com.filevault.modules.auth.service;

import com.filevault.common.exception.AppException;
import com.filevault.common.exception.ResourceNotFoundException;
import com.filevault.config.StorageProperties;
import com.filevault.modules.auth.dto.AuthResponse;
import com.filevault.modules.auth.dto.LoginRequest;
import com.filevault.modules.auth.dto.RegisterRequest;
import com.filevault.modules.user.dto.UserProfileResponse;
import com.filevault.modules.user.entity.Role;
import com.filevault.modules.user.entity.User;
import com.filevault.modules.user.repository.UserRepository;
import com.filevault.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service orchestrating user authentication, account registration, and JWT
 * token issuance.
 *
 * <p>
 * Acts as the bridge between inbound authentication DTOs, Spring Security's
 * credential verification pipeline, and relational database persistence.
 *
 * <p>
 * Key responsibilities:
 * <ul>
 * <li>Enforces uniqueness constraints for usernames and emails before
 * registration.</li>
 * <li>Hashes plain text passwords with salted BCrypt before database
 * storage.</li>
 * <li>Provisions default storage quotas from {@link StorageProperties}.</li>
 * <li>Delegates credential validation to Spring Security's
 * {@link AuthenticationManager}.</li>
 * <li>Mints cryptographically signed HMAC-SHA256 JWT tokens via
 * {@link JwtTokenProvider}.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    /** Database repository for querying and persisting user accounts. */
    private final UserRepository userRepository;

    /** Cryptographic encoder for BCrypt password hashing and verification. */
    private final PasswordEncoder passwordEncoder;

    /**
     * Spring Security manager for executing the credential authentication
     * handshake.
     */
    private final AuthenticationManager authenticationManager;

    /** Provider for generating and signing JWT authorization tokens. */
    private final JwtTokenProvider jwtTokenProvider;

    /**
     * Centralized configuration properties containing default storage quotas and
     * JWT limits.
     */
    private final StorageProperties storageProperties;

    /**
     * Registers a new user account, allocates storage quotas, and returns an
     * initial JWT session.
     *
     * <p>
     * Executes within an atomic database transaction. If any validation fails or an
     * exception
     * occurs, all changes are rolled back automatically.
     *
     * @param request the validated user registration payload containing username,
     *                email, and password
     * @return an {@link AuthResponse} carrying the JWT token, expiration duration,
     *         and sanitized user profile
     * @throws AppException if the chosen username or email is already taken
     */
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        log.info("Attempting to register new user with username: '{}' and email: '{}'",
                request.getUsername(), request.getEmail());

        // Step 1: Enforce unique username constraint
        if (userRepository.existsByUsername(request.getUsername())) {
            log.warn("Registration rejected: username '{}' is already taken", request.getUsername());
            throw new AppException("Username '" + request.getUsername() + "' is already taken", HttpStatus.CONFLICT);
        }

        // Step 2: Enforce unique email constraint
        if (userRepository.existsByEmail(request.getEmail())) {
            log.warn("Registration rejected: email '{}' is already registered", request.getEmail());
            throw new AppException("Email '" + request.getEmail() + "' is already registered", HttpStatus.CONFLICT);
        }

        // Step 3: Hash the plain text password with BCrypt
        String encodedPassword = passwordEncoder.encode(request.getPassword());

        // Step 4: Assemble the persistent User entity with default quota
        long defaultQuota = storageProperties.getQuota().getDefaultUserQuotaBytes();
        User user = User.builder()
                .username(request.getUsername())
                .email(request.getEmail())
                .passwordHash(encodedPassword)
                .role(Role.ROLE_USER)
                .storageQuotaBytes(defaultQuota)
                .usedStorageBytes(0L)
                .build();

        // Step 5: Persist user into PostgreSQL
        User savedUser = userRepository.save(user);
        log.info("Successfully registered user '{}' with UUID: {}", savedUser.getUsername(), savedUser.getId());

        // Step 6: Generate signed JWT token and calculate expiration in seconds
        String token = jwtTokenProvider.generateToken(savedUser.getUsername(), savedUser.getRole().name());
        long expiresInSeconds = storageProperties.getJwt().getExpirationMs() / 1000;

        // Step 7: Construct sanitized profile and return AuthResponse envelope
        UserProfileResponse profileResponse = UserProfileResponse.fromEntity(savedUser);
        return AuthResponse.of(token, expiresInSeconds, profileResponse);
    }

    /**
     * Authenticates an existing user's credentials and issues a fresh JWT
     * authorization token.
     *
     * @param request the login request payload containing username and raw password
     * @return an {@link AuthResponse} carrying the signed JWT token and
     *         authenticated user profile
     * @throws ResourceNotFoundException                                           if
     *                                                                             no
     *                                                                             user
     *                                                                             matches
     *                                                                             the
     *                                                                             provided
     *                                                                             username
     * @throws org.springframework.security.authentication.BadCredentialsException if
     *                                                                             password
     *                                                                             verification
     *                                                                             fails
     */
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        log.info("Processing login request for username: '{}'", request.getUsername());

        // Step 1: Delegate authentication to Spring Security's AuthenticationManager
        // This triggers DaoAuthenticationProvider -> CustomUserDetailsService ->
        // BCryptPasswordEncoder
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));

        // Step 2: Fetch the verified User entity from the database
        User user = userRepository.findByUsername(request.getUsername())
                .orElseThrow(
                        () -> new ResourceNotFoundException("User not found with username: " + request.getUsername()));

        // Step 3: Mint a signed JWT token for the authenticated principal
        String token = jwtTokenProvider.generateToken(authentication);
        long expiresInSeconds = storageProperties.getJwt().getExpirationMs() / 1000;

        log.info("User '{}' successfully authenticated via Spring Security", user.getUsername());

        // Step 4: Package into AuthResponse envelope with sanitized profile
        UserProfileResponse profileResponse = UserProfileResponse.fromEntity(user);
        return AuthResponse.of(token, expiresInSeconds, profileResponse);
    }

    /**
     * Retrieves the sanitized profile and storage usage metrics for an
     * authenticated user.
     *
     * @param username the username extracted from the active JWT security context
     * @return the {@link UserProfileResponse} carrying account details and quota
     *         stats
     * @throws ResourceNotFoundException if the specified user does not exist
     */
    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUserProfile(String username) {
        log.debug("Fetching user profile for username: '{}'", username);
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with username: " + username));
        return UserProfileResponse.fromEntity(user);
    }
}