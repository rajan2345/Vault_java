package com.filevault.modules.audit.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

import java.time.Instant;
import java.util.UUID;

/**
 * JPA Entity mapping the {@code audit_logs} relational table.
 *
 * <p>
 * Represents an immutable, append-only security audit event for compliance
 * and non-repudiation (e.g., file uploads, downloads, deletions, shares, and
 * logins).
 *
 * <p>
 * Stores {@code userId} and {@code fileId} as decoupled {@link UUID} values
 * rather than
 * lazy JPA entity associations so that:
 * <ul>
 * <li>Audit records remain intact even if the referenced user or file is later
 * deleted.</li>
 * <li>Asynchronous background logging ({@code @Async}) never encounters
 * {@code LazyInitializationException}.</li>
 * </ul>
 */
@Entity
@Table(name = "audit_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuditLog {

    /** Globally unique identifier generated automatically via random UUID. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    /**
     * UUID of the user who performed the action.
     * Nullable to support anonymous public file downloads or accounts later deleted
     * ({@code ON DELETE SET NULL}).
     */
    @Column(name = "user_id")
    private UUID userId;

    /**
     * Short uppercase action identifier (e.g., "FILE_UPLOAD", "FILE_DOWNLOAD",
     * "FILE_DELETE").
     */
    @Column(name = "action", nullable = false, length = 50)
    private String action;

    /**
     * Optional UUID of the affected logical file.
     * Kept independent (no foreign key constraint) so audit history survives file
     * deletion.
     */
    @Column(name = "file_id")
    private UUID fileId;

    /**
     * Human-readable event description and contextual metadata (stored as
     * PostgreSQL TEXT).
     */
    @Column(name = "details", columnDefinition = "TEXT")
    private String details;

    /**
     * Client IPv4 or IPv6 address (max 45 characters covers full IPv6 notation).
     */
    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    /**
     * Immutable UTC timestamp automatically recorded when the audit event is
     * persisted.
     */
    @CreationTimestamp
    @Column(name = "timestamp", nullable = false, updatable = false)
    private Instant timestamp;
}