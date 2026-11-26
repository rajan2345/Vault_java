package com.filevault.modules.user.entity;

/**
 * Enumeration representing Role-Based Access Control (RBAC) security roles in
 * the File Vault.
 *
 * <p>
 * Aligned with the PostgreSQL database CHECK constraint declared in
 * {@code V1__initial_schema.sql}:
 * 
 * <pre>
 *   CONSTRAINT chk_users_role CHECK (role IN ('ROLE_USER', 'ROLE_ADMIN'))
 * </pre>
 *
 * <p>
 * Uses the standard Spring Security {@code "ROLE_"} prefix so that framework
 * authorization
 * checks (such as {@code .hasRole("ADMIN")} or
 * {@code @PreAuthorize("hasRole('ADMIN')")})
 * evaluate seamlessly against user authorities without requiring manual string
 * conversion.
 */
public enum Role {

    /**
     * Standard registered user account.
     *
     * <p>
     * Permits standard file vault operations:
     * <ul>
     * <li>Uploading files within personal storage quota limits (default: 10
     * MB).</li>
     * <li>Creating, organizing, and managing personal folders.</li>
     * <li>Searching and filtering personal file metadata.</li>
     * <li>Generating shareable public links and managing direct user-to-user
     * shares.</li>
     * </ul>
     */
    ROLE_USER,

    /**
     * System administrator account.
     *
     * <p>
     * Inherits all {@link #ROLE_USER} privileges and possesses access to privileged
     * operations:
     * <ul>
     * <li>System-wide administration endpoints (under
     * {@code /api/v1/admin/**}).</li>
     * <li>Global storage analytics and content-addressable storage (CAS)
     * deduplication ratios.</li>
     * <li>User account oversight and system audit log inspection.</li>
     * </ul>
     */
    ROLE_ADMIN
}