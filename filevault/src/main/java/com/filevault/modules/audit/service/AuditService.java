package com.filevault.modules.audit.service;

import com.filevault.modules.audit.entity.AuditLog;
import com.filevault.modules.audit.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Asynchronous security audit logging service for the Secure File Vault.
 *
 * <p>
 * Records immutable {@link AuditLog} events on a background thread via
 * {@link Async},
 * ensuring that audit persistence adds zero latency to user-facing HTTP
 * requests.
 * Also provides paginated, newest-first query methods for inspecting the audit
 * trail.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    /** Repository for persisting and querying immutable audit log entries. */
    private final AuditLogRepository auditLogRepository;

    /**
     * Asynchronously records a full security audit event on a background worker
     * thread.
     *
     * <p>
     * Exceptions are caught and logged locally so an audit-write failure never
     * crashes
     * a background thread silently or disrupts user-facing operations.
     *
     * @param userId    optional UUID of the acting user ({@code null} for anonymous
     *                  public actions)
     * @param action    uppercase action identifier (e.g., "FILE_UPLOAD",
     *                  "FILE_DOWNLOAD")
     * @param fileId    optional UUID of the affected logical file
     * @param details   human-readable summary of the event
     * @param ipAddress optional client IPv4 or IPv6 address
     */
    @Async
    public void logEvent(UUID userId, String action, UUID fileId, String details, String ipAddress) {
        try {
            AuditLog auditLog = AuditLog.builder()
                    .userId(userId)
                    .action(action)
                    .fileId(fileId)
                    .details(details)
                    .ipAddress(ipAddress)
                    .build();

            auditLogRepository.save(auditLog);
            log.debug("Recorded audit event: action='{}', userId={}, fileId={}", action, userId, fileId);
        } catch (Exception e) {
            log.error("Failed to persist async audit event (action='{}', userId={}): {}",
                    action, userId, e.getMessage());
        }
    }

    /**
     * Convenience overload for asynchronously logging non-file events (e.g., user
     * login or registration).
     *
     * @param userId  UUID of the acting user
     * @param action  uppercase action identifier (e.g., "USER_LOGIN",
     *                "USER_REGISTER")
     * @param details human-readable summary of the event
     */
    @Async
    public void logEvent(UUID userId, String action, String details) {
        logEvent(userId, action, null, details, null);
    }

    /**
     * Retrieves a paginated slice of all audit events across the system, newest
     * first.
     *
     * @param pageable pagination settings (page number and size)
     * @return a {@link Page} of {@link AuditLog} entries
     */
    @Transactional(readOnly = true)
    public Page<AuditLog> getAllLogs(Pageable pageable) {
        return auditLogRepository.findAllByOrderByTimestampDesc(pageable);
    }

    /**
     * Retrieves a paginated slice of audit events triggered by a specific user,
     * newest first.
     *
     * @param userId   UUID of the target user
     * @param pageable pagination settings
     * @return a {@link Page} of {@link AuditLog} entries for that user
     */
    @Transactional(readOnly = true)
    public Page<AuditLog> getUserLogs(UUID userId, Pageable pageable) {
        return auditLogRepository.findByUserIdOrderByTimestampDesc(userId, pageable);
    }

    /**
     * Retrieves a paginated slice of audit events for a specific file UUID, newest
     * first.
     *
     * @param fileId   UUID of the target file
     * @param pageable pagination settings
     * @return a {@link Page} of {@link AuditLog} entries for that file
     */
    @Transactional(readOnly = true)
    public Page<AuditLog> getFileLogs(UUID fileId, Pageable pageable) {
        return auditLogRepository.findByFileIdOrderByTimestampDesc(fileId, pageable);
    }
}