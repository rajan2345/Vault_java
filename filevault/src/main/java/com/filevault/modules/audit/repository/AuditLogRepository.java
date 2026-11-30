package com.filevault.modules.audit.repository;

import com.filevault.modules.audit.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Spring Data JPA repository for the {@link AuditLog} security audit entity.
 *
 * <p>
 * Provides paginated, newest-first queries across the immutable audit ledger,
 * supporting filtering by user, action type, or affected file UUID.
 */
@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    /**
     * Retrieves all audit events across the entire system, ordered newest first.
     *
     * @param pageable pagination settings (page number and size)
     * @return a {@link Page} of {@link AuditLog} records
     */
    Page<AuditLog> findAllByOrderByTimestampDesc(Pageable pageable);

    /**
     * Retrieves all audit events triggered by a specific user, ordered newest
     * first.
     *
     * @param userId   the UUID of the acting user
     * @param pageable pagination settings
     * @return a {@link Page} of {@link AuditLog} records for that user
     */
    Page<AuditLog> findByUserIdOrderByTimestampDesc(UUID userId, Pageable pageable);

    /**
     * Retrieves all audit events matching a specific action code (e.g.,
     * "FILE_DELETE"), ordered newest first.
     *
     * @param action   the uppercase action identifier
     * @param pageable pagination settings
     * @return a {@link Page} of matching {@link AuditLog} records
     */
    Page<AuditLog> findByActionOrderByTimestampDesc(String action, Pageable pageable);

    /**
     * Retrieves the complete audit history for a specific file UUID, ordered newest
     * first.
     *
     * @param fileId   the UUID of the logical file
     * @param pageable pagination settings
     * @return a {@link Page} of {@link AuditLog} records for that file
     */
    Page<AuditLog> findByFileIdOrderByTimestampDesc(UUID fileId, Pageable pageable);
}