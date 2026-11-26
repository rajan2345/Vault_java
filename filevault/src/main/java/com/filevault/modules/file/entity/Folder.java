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
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA Entity mapping the {@code folders} relational table.
 *
 * <p>
 * Represents a hierarchical directory node in a user's vault storage tree.
 * Supports arbitrary folder nesting via a self-referencing adjacency list
 * pattern
 * ({@link #parent}).
 *
 * <p>
 * Enforces composite uniqueness on {@code (user_id, parent_id, name)}, ensuring
 * that
 * sibling folders within the same parent directory cannot share identical
 * names.
 */
@Entity
@Table(name = "folders", uniqueConstraints = {
        @UniqueConstraint(name = "uq_folders_user_parent_name", columnNames = { "user_id", "parent_id", "name" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Folder {

    /** Globally unique identifier generated automatically via random UUID. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    /**
     * The user account that owns and controls this directory node.
     * Loaded lazily to avoid unnecessary queries when inspecting folder metadata.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** User-visible directory name (max 255 characters). */
    @Column(name = "name", nullable = false, length = 255)
    private String name;

    /**
     * Self-referencing link to the parent directory node in the hierarchy.
     * Evaluates to {@code null} if this folder resides at the root level of the
     * user's vault.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Folder parent;

    /**
     * Immutable audit timestamp recording when this directory was first created.
     */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Audit timestamp recording when this directory was last renamed or moved. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * Helper method indicating whether this directory resides at the root of the
     * vault.
     *
     * @return {@code true} if this folder has no parent; {@code false} otherwise
     */
    public boolean isRoot() {
        return this.parent == null;
    }
}