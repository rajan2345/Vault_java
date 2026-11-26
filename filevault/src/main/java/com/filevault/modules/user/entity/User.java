package com.filevault.modules.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA Entity mapping the {@code users} relational database table.
 *
 * <p>
 * Represents a registered user account within the Content-Addressable Storage
 * File Vault,
 * capturing credentials, assigned RBAC authority, and storage quota accounting
 * metrics.
 *
 * <p>
 * Aligned with the schema defined in {@code V1__initial_schema.sql}:
 * <ul>
 * <li>UUID primary key to prevent user enumeration attacks.</li>
 * <li>Unique constraints on username and email addresses.</li>
 * <li>Strict {@link Role} enumeration mapping matching database CHECK
 * constraints.</li>
 * <li>Default 10 MB storage quota limit with cumulative usage tracking.</li>
 * <li>Automatic timestamp auditing for account creation and profile
 * modifications.</li>
 * </ul>
 */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    /**
     * Globally unique 128-bit identifier generated automatically via random UUID.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    /** Unique login handle chosen by the user (max 50 characters). */
    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    /** Unique contact and recovery email address (max 255 characters). */
    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;

    /** Secure BCrypt salted password hash (never stores plain text). */
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    /** Role-Based Access Control authority level stored as a string name. */
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    /**
     * Maximum storage limit in bytes allocated to this user account (default: 10
     * MB).
     */
    @Builder.Default
    @Column(name = "storage_quota_bytes", nullable = false)
    private Long storageQuotaBytes = 10485760L;

    /** Total logical storage in bytes currently consumed by this user's files. */
    @Builder.Default
    @Column(name = "used_storage_bytes", nullable = false)
    private Long usedStorageBytes = 0L;

    /** Audit timestamp recording when the user registered (immutable). */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Audit timestamp recording when the user account was last modified. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}