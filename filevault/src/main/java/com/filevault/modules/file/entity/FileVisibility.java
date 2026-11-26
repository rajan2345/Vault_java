package com.filevault.modules.file.entity;

/**
 * Access-control enumeration defining the visibility scope of a user's file.
 *
 * <p>
 * Enforces type safety across the storage layer and strictly mirrors the
 * PostgreSQL
 * database constraint:
 * {@code CHECK (visibility IN ('PRIVATE', 'PUBLIC', 'SHARED'))}.
 *
 * <p>
 * Mapped in JPA entities using {@code @Enumerated(EnumType.STRING)} to
 * guarantee
 * that changes to constant ordering never corrupt database values.
 */
public enum FileVisibility {

    /**
     * File is private and accessible exclusively by its owner.
     * This is the default visibility assigned upon file creation.
     */
    PRIVATE,

    /**
     * File is publicly accessible to any client possessing an active public
     * download token,
     * without requiring authentication.
     */
    PUBLIC,

    /**
     * File is explicitly shared with specific registered users via the file sharing
     * subsystem.
     */
    SHARED
}
