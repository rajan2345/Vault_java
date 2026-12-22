package com.filevault.modules.admin.service;

import com.filevault.common.exception.AppException;
import com.filevault.common.exception.ResourceNotFoundException;
import com.filevault.modules.file.dto.FileResponse;
import com.filevault.modules.file.entity.FileContent;
import com.filevault.modules.file.entity.UserFile;
import com.filevault.modules.file.repository.FileContentRepository;
import com.filevault.modules.file.repository.UserFileRepository;
import com.filevault.modules.file.service.StorageService;
import com.filevault.modules.user.dto.StorageStatsResponse;
import com.filevault.modules.user.dto.UserProfileResponse;
import com.filevault.modules.user.entity.User;
import com.filevault.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;

import java.util.UUID;

/**
 * Administrative service providing system-wide oversight, global CAS
 * deduplication
 * analytics, user quota management, and moderation file deletion.
 *
 * <p>
 * Intended exclusively for endpoints restricted to {@code ROLE_ADMIN}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    /** Repository for querying and updating user accounts and storage quotas. */
    private final UserRepository userRepository;

    /**
     * Repository for inspecting and moderating logical user files across all
     * accounts.
     */
    private final UserFileRepository userFileRepository;

    /**
     * Repository for querying global physical CAS storage metrics and reference
     * counts.
     */
    private final FileContentRepository fileContentRepository;

    /**
     * Storage abstraction for deleting orphaned physical blobs when reference count
     * reaches 0.
     */
    private final StorageService storageService;

    /**
     * Computes system-wide Content-Addressable Storage deduplication statistics
     * across all users.
     *
     * @return {@link StorageStatsResponse} containing global logical vs. physical
     *         byte metrics
     */
    @Cacheable(value = "systemStats", sync = true)
    @Transactional(readOnly = true)
    public StorageStatsResponse getSystemStorageStats() {
        long totalLogicalBytes = userRepository.findAll().stream()
                .mapToLong(User::getUsedStorageBytes)
                .sum();
        long totalPhysicalBytes = fileContentRepository.getTotalPhysicalStorageBytes();
        long totalUserFilesCount = userFileRepository.count();
        long totalUniqueFilesCount = fileContentRepository.count();

        return StorageStatsResponse.of(
                totalLogicalBytes,
                totalPhysicalBytes,
                totalUserFilesCount,
                totalUniqueFilesCount);
    }

    /**
     * Retrieves a paginated list of all registered user accounts and their storage
     * usage.
     *
     * @param pageable pagination and sorting configuration
     * @return a {@link Page} of sanitized {@link UserProfileResponse} DTOs
     */
    @Transactional(readOnly = true)
    public Page<UserProfileResponse> getAllUsers(Pageable pageable) {
        return userRepository.findAll(pageable).map(UserProfileResponse::fromEntity);
    }

    /**
     * Retrieves a paginated list of all logical files stored across the entire
     * platform.
     *
     * @param pageable pagination and sorting configuration
     * @return a {@link Page} of sanitized {@link FileResponse} DTOs
     */
    @Transactional(readOnly = true)
    public Page<FileResponse> getAllFiles(Pageable pageable) {
        return userFileRepository.findAll(pageable).map(FileResponse::fromEntity);
    }

    /**
     * Updates a specific user's maximum storage quota limit in bytes.
     *
     * @param userId        UUID of the target user account
     * @param newQuotaBytes new storage quota limit in bytes (must be non-negative)
     * @return the updated {@link UserProfileResponse} DTO
     */
    @Transactional
    public UserProfileResponse updateUserQuota(UUID userId, long newQuotaBytes) {
        if (newQuotaBytes < 0) {
            throw new AppException("Storage quota cannot be negative", HttpStatus.BAD_REQUEST);
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        user.setStorageQuotaBytes(newQuotaBytes);
        User saved = userRepository.save(user);
        log.info("Admin updated storage quota for user '{}' to {} bytes", saved.getUsername(), newQuotaBytes);
        return UserProfileResponse.fromEntity(saved);
    }

    /**
     * Administratively deletes any user's file, refunds their quota, and prunes the
     * physical CAS blob from disk if no other references remain.
     *
     * @param fileId UUID of the logical file to remove
     */
    @CacheEvict(value = "systemStats", allEntries = true)
    @Transactional
    public void deleteAnyFile(UUID fileId) {
        UserFile userFile = userFileRepository.findById(fileId)
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));

        User owner = userFile.getUser();
        FileContent content = userFile.getContent();
        long fileSize = userFile.getFileSizeBytes();

        userFileRepository.delete(userFile);
        userFileRepository.flush();

        owner.setUsedStorageBytes(Math.max(0L, owner.getUsedStorageBytes() - fileSize));
        userRepository.save(owner);

        content.decrementRefCount();
        if (content.getReferenceCount() == 0) {
            String storagePath = content.getStoragePath();
            fileContentRepository.delete(content);
            storageService.delete(storagePath);
            log.info("Admin deleted file '{}' and pruned orphaned CAS blob at '{}'", fileId, storagePath);
        } else {
            fileContentRepository.save(content);
            log.info("Admin deleted file '{}' (remaining CAS refCount={})", fileId, content.getReferenceCount());
        }
    }
}