package com.filevault.modules.file.entity;

import com.filevault.modules.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA Entity mapping the {@code idempotency_keys} table.
 *
 * <p>
 * Tracks client-supplied {@code Idempotency-Key} headers per user so that
 * network retries of {@code POST /api/v1/files/upload} return the original
 * {@code UploadResponse} without creating duplicate files or double-charging
 * storage quota.
 */
@Entity
@Table(name = "idempotency_keys", uniqueConstraints = {
        @UniqueConstraint(name = "uq_idempotency_user_key", columnNames = { "user_id", "idempotency_key" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IdempotencyKey {

    /** Globally unique primary key generated automatically. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    /** The authenticated user who initiated the upload request. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** Client-provided idempotency token scoped per user (max 128 chars). */
    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    /**
     * The logical {@link UserFile} created by the original request.
     * Cascade-deleted at the DB level if the user deletes the file.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "file_id", nullable = false)
    private UserFile file;

    /**
     * Records whether the original upload hit CAS deduplication so retries
     * return the exact same {@code UploadResponse}.
     */
    @Column(name = "deduplicated", nullable = false)
    private boolean deduplicated;

    /** UTC timestamp when this idempotency record was created. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}