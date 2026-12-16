package com.filevault.modules.share.dto;

import com.filevault.modules.share.entity.FileShare.SharePermission;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.validation.constraints.Future;
import java.time.Instant;

/**
 * Data Transfer Object (DTO) for requesting an explicit file share with another
 * user.
 *
 * <p>
 * Accepts the recipient's human-readable {@code targetUsername} (rather than an
 * internal
 * database UUID) and the desired {@link SharePermission} ({@code READ} or
 * {@code DOWNLOAD}).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShareRequest {

    /** Username of the registered recipient user to grant file access to. */
    @NotBlank(message = "Recipient username is required")
    private String targetUsername;

    /**
     * Access permission level granted to the recipient ({@code READ} or
     * {@code DOWNLOAD}).
     * Uses {@code @NotNull} because Bean Validation applies {@code @NotBlank} only
     * to Strings.
     */
    @NotNull(message = "Share permission is required (READ or DOWNLOAD)")
    private SharePermission permission;

    /**
     * Optional ISO-8601 UTC expiration timestamp (e.g.,
     * {@code "2026-12-31T23:59:59Z"}).
     * Omit or pass {@code null} for a permanent share.
     */
    @Future(message = "Expiration timestamp must be in the future")
    private Instant expiresAt;
}