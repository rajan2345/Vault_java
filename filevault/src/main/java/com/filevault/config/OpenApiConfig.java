package com.filevault.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration class for OpenAPI 3 / Swagger interactive API documentation.
 *
 * <p>
 * Configures application metadata (title, description, version, license)
 * and registers the global JWT Bearer security scheme, enabling developers and
 * testers
 * to authenticate directly within the Swagger UI web console (at
 * {@code /swagger-ui.html})
 * using the "Authorize" 🔒 dialog.
 */
@Configuration
public class OpenApiConfig {

    /** Name identifier for the JWT Bearer authentication scheme in Swagger UI. */
    private static final String SECURITY_SCHEME_NAME = "Bearer Authentication";

    /**
     * Constructs and registers the custom {@link OpenAPI} bean consumed by
     * SpringDoc.
     *
     * <p>
     * Adds application metadata and binds the JWT Bearer token authentication
     * requirement globally to all endpoints.
     *
     * @return fully configured {@link OpenAPI} specification bean
     */
    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Secure File Vault API")
                        .version("1.0.0")
                        .description("Production-grade Content-Addressable Storage (CAS) backend featuring "
                                + "cryptographic SHA-256 deduplication, magic-byte MIME validation, "
                                + "Token Bucket rate limiting, and JWT authentication.")
                        .contact(new Contact()
                                .name("File Vault Engineering")
                                .email("support@filevault.com"))
                        .license(new License()
                                .name("Apache 2.0")
                                .url("https://www.apache.org/licenses/LICENSE-2.0")))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Enter your JWT token obtained from /api/v1/auth/login. "
                                        + "Example: 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...'")));
    }
}