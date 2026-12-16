package com.filevault.modules.admin.controller;

import com.filevault.common.dto.ApiResponse;
import com.filevault.modules.admin.service.AdminService;
import com.filevault.modules.file.dto.FileResponse;
import com.filevault.modules.user.dto.StorageStatsResponse;
import com.filevault.modules.user.dto.UserProfileResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.filevault.modules.audit.entity.AuditLog;
import com.filevault.modules.audit.service.AuditService;

import java.util.UUID;

/**
 * REST controller exposing administrative endpoints under
 * {@code /api/v1/admin}.
 *
 * <p>
 * All routes in this controller are restricted to users holding
 * {@code ROLE_ADMIN}
 * (enforced by {@code SecurityConfig}). Provides global CAS deduplication
 * analytics,
 * paginated user and file oversight, quota adjustments, and moderation file
 * deletion.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@Tag(name = "Admin Panel", description = "Admin-only endpoints for system analytics, user management, and file moderation")
@SecurityRequirement(name = "BearerAuth")
public class AdminController {

    /**
     * Service executing system-wide analytics, quota updates, and moderation
     * actions.
     */
    private final AdminService adminService;

    /** Service for querying paginated security audit trail events. */
    private final AuditService auditService;

    /**
     * Retrieves platform-wide Content-Addressable Storage (CAS) deduplication
     * statistics.
     *
     * @return HTTP 200 OK wrapping {@link StorageStatsResponse} across all users
     */
    @GetMapping("/stats")
    @Operation(summary = "Get system-wide storage stats", description = "Returns global logical vs. physical byte usage and overall CAS deduplication savings.")
    public ResponseEntity<ApiResponse<StorageStatsResponse>> getSystemStats() {
        StorageStatsResponse stats = adminService.getSystemStorageStats();
        return ResponseEntity.ok(ApiResponse.success(stats, "System storage statistics retrieved successfully"));
    }

    /**
     * Retrieves a paginated list of all registered users and their storage usage.
     *
     * @param pageable pagination and sorting settings (defaults to 20 users per
     *                 page, newest first)
     * @return HTTP 200 OK wrapping a {@link Page} of {@link UserProfileResponse}
     *         DTOs
     */
    @GetMapping("/users")
    @Operation(summary = "List all users", description = "Returns a paginated list of all user accounts and their storage quota metrics.")
    public ResponseEntity<ApiResponse<Page<UserProfileResponse>>> getAllUsers(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<UserProfileResponse> users = adminService.getAllUsers(pageable);
        return ResponseEntity.ok(ApiResponse.success(users, "Users retrieved successfully"));
    }

    /**
     * Retrieves a paginated list of all files stored across the entire platform.
     *
     * @param pageable pagination and sorting settings (defaults to 20 files per
     *                 page, newest first)
     * @return HTTP 200 OK wrapping a {@link Page} of {@link FileResponse} DTOs
     */
    @GetMapping("/files")
    @Operation(summary = "List all files", description = "Returns a paginated list of all logical files across all users.")
    public ResponseEntity<ApiResponse<Page<FileResponse>>> getAllFiles(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<FileResponse> files = adminService.getAllFiles(pageable);
        return ResponseEntity.ok(ApiResponse.success(files, "All files retrieved successfully"));
    }

    /**
     * Updates the maximum storage quota limit (in bytes) for a specific user
     * account.
     *
     * @param userId     UUID of the user whose quota is being updated (extracted
     *                   from the URL path)
     * @param quotaBytes new storage limit in bytes (passed as
     *                   {@code ?quotaBytes=...})
     * @return HTTP 200 OK wrapping the updated {@link UserProfileResponse}
     */
    @PatchMapping("/users/{userId}/quota")
    @Operation(summary = "Update user storage quota", description = "Adjusts a user's maximum storage limit in bytes.")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateUserQuota(
            @PathVariable UUID userId,
            @RequestParam long quotaBytes) {
        log.info("Admin HTTP PATCH /api/v1/admin/users/{}/quota -> {} bytes", userId, quotaBytes);
        UserProfileResponse updated = adminService.updateUserQuota(userId, quotaBytes);
        return ResponseEntity.ok(ApiResponse.success(updated, "User storage quota updated successfully"));
    }

    /**
     * Administratively deletes any user's file, refunds their quota, and prunes the
     * disk blob if unreferenced.
     *
     * @param fileId UUID of the file to delete (extracted from the URL path)
     * @return HTTP 200 OK confirming deletion
     */
    @DeleteMapping("/files/{fileId}")
    @Operation(summary = "Admin delete file", description = "Deletes any user's file for moderation, refunds quota, and prunes unreferenced CAS blobs.")
    public ResponseEntity<ApiResponse<Void>> deleteAnyFile(@PathVariable UUID fileId) {
        log.info("Admin HTTP DELETE /api/v1/admin/files/{}", fileId);
        adminService.deleteAnyFile(fileId);
        return ResponseEntity.ok(ApiResponse.success(null, "File deleted by admin successfully"));
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "List security audit logs", description = "Returns a paginated, newest-first audit trail of uploads, shares, previews, downloads, and deletions.")
    public ResponseEntity<ApiResponse<Page<AuditLog>>> getAuditLogs(
            @PageableDefault(size = 20, sort = "timestamp", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<AuditLog> logs = auditService.getAllLogs(pageable);
        return ResponseEntity.ok(ApiResponse.success(logs, "Audit logs retrieved successfully"));
    }
}