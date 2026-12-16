package com.filevault.modules.share.entity;

import com.filevault.modules.file.entity.UserFile;
import com.filevault.modules.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
 * JPA Entity mapping the {@code file_shares} relational table.
 *
 * <p>
 * Represents an explicit access-control grant allowing a file owner to share
 * a specific {@link UserFile} with another registered {@link User} under a
 * defined
 * {@link SharePermission} ({@code READ} or {@code DOWNLOAD}).
 *
 * <p>
 * Enforces composite uniqueness on {@code (file_id, shared_with_user_id)} so a
 * recipient has at most one active share grant per file.
 */
@Entity
@Table(name = "file_shares", uniqueConstraints = {
        @UniqueConstraint(name = "uq_file_shares_file_user", columnNames = { "file_id", "shared_with_user_id" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FileShare {

    /**
     * Granular access-control permission levels for explicit user-to-user file
     * shares.
     * Mirrors PostgreSQL constraint:
     * {@code CHECK (permission IN ('READ', 'DOWNLOAD'))}.
     */
    public enum SharePermission {
        /** Recipient may view file metadata only. */
        READ,
        /** Recipient may view file metadata and stream-download the physical file. */
        DOWNLOAD
    }

    /** Globally unique identifier generated automatically via random UUID. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    /**
     * The logical user file being shared.
     * Deleting the file automatically cascades and removes all associated share
     * grants.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "file_id", nullable = false)
    private UserFile file;

    /**
     * The registered recipient user granted access to the file.
     * Deleting the recipient account automatically cascades and removes their share
     * grants.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shared_with_user_id", nullable = false)
    private User sharedWithUser;

    /**
     * Access permission level granted to the recipient ({@code READ} or
     * {@code DOWNLOAD}).
     * Defaults to {@link SharePermission#READ}.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "permission", nullable = false, length = 20)
    @Builder.Default
    private SharePermission permission = SharePermission.READ;

    /**
     * Immutable audit timestamp recording when the file share grant was created.
     */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Optional UTC timestamp when this share grant expires.
     * {@code null} indicates a permanent share that never expires.
     */
    @Column(name = "expires_at")
    private Instant expiresAt;

    /**
     * Checks whether this share grant has passed its configured expiration time.
     *
     * @return {@code true} if {@code expiresAt} is set and strictly in the past;
     *         {@code false} otherwise
     */
    public boolean isExpired() {
        return expiresAt != null && Instant.now().isAfter(expiresAt);
    }
}