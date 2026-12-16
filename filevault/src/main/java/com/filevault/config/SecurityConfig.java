package com.filevault.config;

import com.filevault.ratelimit.RateLimitFilter;
import com.filevault.security.CustomUserDetailsService;
import com.filevault.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

/**
 * Central security configuration for the Content-Addressable Storage File
 * Vault.
 *
 * <p>
 * Configures Spring Security's {@link SecurityFilterChain} for a stateless REST
 * API:
 * <ul>
 * <li>Disables CSRF protection (stateless JWT Bearer token
 * authentication).</li>
 * <li>Enforces {@link SessionCreationPolicy#STATELESS} (zero server-side
 * session allocation).</li>
 * <li>Configures Cross-Origin Resource Sharing (CORS) for external frontend
 * clients.</li>
 * <li>Declares authorization rules: public auth/docs/shares vs. protected
 * domain endpoints.</li>
 * <li>Injects {@link JwtAuthenticationFilter} prior to username-password
 * authentication.</li>
 * <li>Provides beans for {@link PasswordEncoder} (BCrypt) and
 * {@link AuthenticationManager}.</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    /** Custom filter for intercepting requests and parsing JWT Bearer tokens. */
    private final JwtAuthenticationFilter jwtAuthFilter;

    private final RateLimitFilter rateLimitFilter;

    /**
     * Custom user details service for loading principal identities and authorities.
     */
    private final CustomUserDetailsService userDetailsService;

    /**
     * Configures the HTTP security filter chain, endpoint matchers, session policy,
     * and CORS.
     *
     * @param http the {@link HttpSecurity} builder to configure
     * @return the configured and built {@link SecurityFilterChain}
     * @throws Exception if an error occurs while assembling the security pipeline
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Disable CSRF since REST API uses stateless Bearer tokens (not browser
                // cookies)
                .csrf(AbstractHttpConfigurer::disable)

                // Enable CORS with custom configuration source
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))

                // Enforce stateless session policy (no HttpSession created or used)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // Configure endpoint authorization rules
                .authorizeHttpRequests(auth -> auth
                        // Public authentication endpoints (registration, login)
                        .requestMatchers("/api/v1/auth/**").permitAll()

                        // Public file download links via unique token
                        .requestMatchers("/api/v1/shares/public/**").permitAll()

                        // OpenAPI 3 / Swagger interactive documentation UI and assets
                        .requestMatchers(
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/viewer.html")
                        .permitAll()

                        // Spring Boot Actuator health and metrics probes
                        .requestMatchers("/actuator/**").permitAll()

                        // Allow all CORS pre-flight OPTIONS requests
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                        // Administrative endpoints strictly restricted to ROLE_ADMIN
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")

                        // All other application endpoints strictly require authentication
                        .anyRequest().authenticated())

                // Wire custom authentication provider with BCrypt password encoder
                .authenticationProvider(authenticationProvider())

                // Insert custom JWT filter before the standard
                // UsernamePasswordAuthenticationFilter
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)

                // Insert rate limit filter immediately after JWT filter (so username is
                // available in SecurityContext)
                .addFilterAfter(rateLimitFilter, JwtAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Configures the DAO authentication provider wiring our custom user details
     * service
     * via constructor injection (Spring Security 7+ standard) and BCrypt password
     * encoder.
     *
     * @return the configured {@link AuthenticationProvider} bean
     */
    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    /**
     * Exposes Spring's central {@link AuthenticationManager} bean for user
     * authentication in auth services.
     *
     * @param config the Spring authentication configuration
     * @return the managed {@link AuthenticationManager}
     * @throws Exception if unable to retrieve the authentication manager
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    /**
     * Provides the password encoder bean using the BCrypt strong hashing algorithm
     * with salt.
     *
     * @return the {@link PasswordEncoder} instance (BCrypt with strength 12)
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /**
     * Configures Cross-Origin Resource Sharing (CORS) rules for web frontend
     * integration.
     *
     * @return the configured {@link CorsConfigurationSource}
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(List.of("*"));
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(Arrays.asList("Authorization", "Retry-After", "Content-Disposition"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}