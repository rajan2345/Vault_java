package com.filevault.modules.user.dto;

import com.filevault.modules.user.entity.Role;
import com.filevault.modules.user.entity.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

/**
 * Data Transfer Object (DTO) providing sanitized user profile information and
 * storage quota metrics.
 *
 * <p>
 * Returned by user account endpoints to present identity details and storage
 * consumption.
 * Shields internal domain state by excluding sensitive security attributes
 * (such as the BCrypt
 * password hash) and decoupling the public API response contract from database
 * entity schema changes.
 *
 * <p>
 * Includes derived quota metrics:
 * <ul>
 * <li>{@code availableStorageBytes}: remaining free storage capacity.</li>
 * <li>{@code usagePercentage}: ratio of consumed storage relative to total
 * allocated quota.</li>
 * </ul>
 */
@Getter
@Builder
@AllArgsConstructor
public class UserProfileResponse {

    /** The unique identifier of the user account. */
    private final UUID id;

    /** The unique username / login handle. */
    private final String username;

    /** The registered contact email address. */
    private final String email;

    /** The assigned Role-Based Access Control authority level. */
    private final Role role;

    /**
     * Total storage quota in bytes allocated to this user account (e.g. 10 MB =
     * 10,485,760 bytes).
     */
    private final Long storageQuotaBytes;

    /** Logical storage in bytes currently consumed by the user's active files. */
    private final Long usedStorageBytes;

    /**
     * Remaining unallocated storage capacity in bytes available for new uploads.
     */
    private final Long availableStorageBytes;

    /**
     * Percentage of allocated storage quota currently consumed, rounded to two
     * decimal places.
     */
    private final Double usagePercentage;

    /** Audit timestamp recording when the account was registered. */
    private final Instant createdAt;

    /**
     * Factory method mapping a persistent {@link User} entity to a sanitized
     * {@link UserProfileResponse} DTO.
     *
     * <p>
     * Calculates remaining available storage and quota consumption percentage while
     * stripping
     * sensitive credential data.
     *
     * @param user the managed user database entity
     * @return a populated and sanitized {@link UserProfileResponse} instance
     */
    public static UserProfileResponse fromEntity(User user) {
        long quota = user.getStorageQuotaBytes() != null ? user.getStorageQuotaBytes() : 0L;
        long used = user.getUsedStorageBytes() != null ? user.getUsedStorageBytes() : 0L;
        long available = Math.max(0L, quota - used);

        double percentage = (quota > 0)
                ? Math.round(((double) used / quota) * 10000.0) / 100.0
                : 0.0;

        return UserProfileResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .role(user.getRole())
                .storageQuotaBytes(quota)
                .usedStorageBytes(used)
                .availableStorageBytes(available)
                .usagePercentage(percentage)
                .createdAt(user.getCreatedAt())
                .build();
    }
}