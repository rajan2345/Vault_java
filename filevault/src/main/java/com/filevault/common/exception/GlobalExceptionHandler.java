package com.filevault.common.exception;

import com.filevault.common.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.HashMap;
import java.util.Map;

/**
 * Centralized exception interceptor for all REST controllers in the
 * application.
 *
 * <p>
 * Annotated with {@link RestControllerAdvice}, this class catches exceptions
 * thrown
 * across any layer (controllers, services, filters) and translates them into
 * uniform,
 * RFC 7807-compliant {@link ErrorResponse} JSON payloads.
 *
 * <p>
 * Handles:
 * <ul>
 * <li>All custom {@link AppException} domain exceptions (404, 400, 429).</li>
 * <li>Bean Validation failures with field-level diagnostic maps (400).</li>
 * <li>Multipart file size limit breaches (413).</li>
 * <li>Spring Security authentication and authorization failures (401,
 * 403).</li>
 * <li>Unexpected server-side exceptions with internal logging (500).</li>
 * </ul>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Handles all custom domain exceptions inheriting from {@link AppException}.
     *
     * <p>
     * Extracts the pre-configured {@link HttpStatus} from the exception. If the
     * exception
     * is a {@link RateLimitExceededException}, it dynamically injects the standard
     * HTTP
     * {@code Retry-After} header into the response.
     *
     * @param ex      the custom domain exception
     * @param request the current HTTP servlet request
     * @return a {@link ResponseEntity} wrapping the formatted {@link ErrorResponse}
     */
    @ExceptionHandler(AppException.class)
    public ResponseEntity<ErrorResponse> handleAppException(
            AppException ex,
            HttpServletRequest request) {

        ErrorResponse errorResponse = ErrorResponse.of(
                ex.getStatus(),
                ex.getMessage(),
                request.getRequestURI());

        HttpHeaders headers = new HttpHeaders();
        if (ex instanceof RateLimitExceededException rateLimitEx) {
            headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(rateLimitEx.getRetryAfterSeconds()));
        }

        return new ResponseEntity<>(errorResponse, headers, ex.getStatus());
    }

    /**
     * Handles form and DTO validation failures triggered by {@code @Valid}
     * annotations.
     *
     * <p>
     * Iterates over all field errors in the binding result and constructs a
     * key-value
     * map (e.g., {@code "email": "Must be a valid email address"}) so clients can
     * highlight
     * specific invalid input fields.
     *
     * @param ex      the validation exception thrown by Spring MVC
     * @param request the current HTTP servlet request
     * @return a 400 Bad Request {@link ResponseEntity} with the field-level error
     *         map
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(
            MethodArgumentNotValidException ex,
            HttpServletRequest request) {

        Map<String, String> validationErrors = new HashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(fieldError -> validationErrors.put(fieldError.getField(), fieldError.getDefaultMessage()));

        ErrorResponse errorResponse = ErrorResponse.ofValidation(
                "Validation failed for one or more request fields.",
                request.getRequestURI(),
                validationErrors);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    /**
     * Handles file uploads that exceed the multipart maximum limits defined in
     * {@code application.yaml}.
     *
     * @param ex      the size limit exception
     * @param request the current HTTP servlet request
     * @return a 413 Payload Too Large {@link ResponseEntity}
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxSizeException(
            MaxUploadSizeExceededException ex,
            HttpServletRequest request) {

        ErrorResponse errorResponse = ErrorResponse.of(
                HttpStatus.CONTENT_TOO_LARGE,
                "Uploaded file exceeds the maximum permitted size limit.",
                request.getRequestURI());

        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(errorResponse);
    }

    /**
     * Handles invalid credentials during login attempts.
     *
     * @param ex      the bad credentials exception from Spring Security
     * @param request the current HTTP servlet request
     * @return a 401 Unauthorized {@link ResponseEntity}
     */
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentials(
            BadCredentialsException ex,
            HttpServletRequest request) {

        ErrorResponse errorResponse = ErrorResponse.of(
                HttpStatus.UNAUTHORIZED,
                "Invalid username or password.",
                request.getRequestURI());

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorResponse);
    }

    /**
     * Handles attempts to access resources without sufficient permissions or roles.
     *
     * @param ex      the access denied exception from Spring Security
     * @param request the current HTTP servlet request
     * @return a 403 Forbidden {@link ResponseEntity}
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            AccessDeniedException ex,
            HttpServletRequest request) {

        ErrorResponse errorResponse = ErrorResponse.of(
                HttpStatus.FORBIDDEN,
                "You do not have permission to access this resource.",
                request.getRequestURI());

        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorResponse);
    }

    /**
     * Catch-all fallback handler for any unhandled or unexpected server exceptions.
     *
     * <p>
     * Logs the full exception stack trace internally via SLF4J for developer
     * diagnostics,
     * while returning a sanitized, generic 500 error message to the client to avoid
     * leaking
     * internal database queries, file paths, or infrastructure details (OWASP
     * security rule).
     *
     * @param ex      the unexpected exception
     * @param request the current HTTP servlet request
     * @return a 500 Internal Server Error {@link ResponseEntity}
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGlobalException(
            Exception ex,
            HttpServletRequest request) {

        log.error("Unhandled internal server exception at URI [{}]: ", request.getRequestURI(), ex);

        ErrorResponse errorResponse = ErrorResponse.of(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected internal server error occurred. Please contact support if the issue persists.",
                request.getRequestURI());

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
    }
}