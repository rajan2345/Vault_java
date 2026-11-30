package com.filevault.modules.share.service;

import com.filevault.common.exception.AppException;
import com.filevault.common.exception.ResourceNotFoundException;
import com.filevault.modules.file.dto.FileResponse;
import com.filevault.modules.file.entity.FileVisibility;
import com.filevault.modules.file.entity.UserFile;
import com.filevault.modules.file.repository.UserFileRepository;
import com.filevault.modules.file.service.FileService.FileDownload;
import com.filevault.modules.file.service.StorageService;
import com.filevault.modules.share.dto.ShareRequest;
import com.filevault.modules.share.entity.FileShare;
import com.filevault.modules.share.entity.FileShare.SharePermission;
import com.filevault.modules.share.repository.FileShareRepository;
import com.filevault.modules.user.entity.User;
import com.filevault.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Business service managing file sharing, permission grants, visibility
 * changes,
 * and access-controlled downloads for shared and public files.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShareService {

    /** Repository for looking up file owners and recipient user accounts. */
    private final UserRepository userRepository;

    /**
     * Repository for verifying file ownership, updating visibility, and tracking
     * downloads.
     */
    private final UserFileRepository userFileRepository;

    /** Repository for managing explicit user-to-user share grants. */
    private final FileShareRepository fileShareRepository;

    /**
     * Storage abstraction for loading streamable file resources on authorized
     * downloads.
     */
    private final StorageService storageService;

    /**
     * Immutable DTO record representing an explicit user-to-user file share grant.
     *
     * @param id                 UUID of the share record
     * @param fileId             UUID of the shared file
     * @param filename           name of the shared file
     * @param sharedWithUsername username of the recipient granted access
     * @param permission         granted permission level ({@code READ} or
     *                           {@code DOWNLOAD})
     * @param createdAt          timestamp when the share was created
     */
    public record ShareSummary(
            UUID id,
            UUID fileId,
            String filename,
            String sharedWithUsername,
            SharePermission permission,
            Instant createdAt) {

        /**
         * Static factory method converting a {@link FileShare} entity into a safe
         * {@link ShareSummary}.
         *
         * @param share the persistent {@link FileShare} entity
         * @return a sanitized {@link ShareSummary} record
         */
        public static ShareSummary fromEntity(FileShare share) {
            return new ShareSummary(
                    share.getId(),
                    share.getFile().getId(),
                    share.getFile().getFilename(),
                    share.getSharedWithUser().getUsername(),
                    share.getPermission(),
                    share.getCreatedAt());
        }
    }

    /**
     * Shares a file with another registered user (or updates an existing share's
     * permission).
     *
     * <p>
     * Automatically transitions the file's visibility from {@code PRIVATE} to
     * {@code SHARED}
     * if it is not already {@code PUBLIC}.
     *
     * @param ownerUsername username of the file owner
     * @param fileId        UUID of the file to share
     * @param request       validated share payload containing
     *                      {@code targetUsername} and {@code permission}
     * @return the created or updated {@link ShareSummary}
     */
    @Transactional
    public ShareSummary shareWithUser(String ownerUsername, UUID fileId, ShareRequest request) {
        User owner = getUserByUsername(ownerUsername);
        UserFile userFile = userFileRepository.findByIdAndUserId(fileId, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));

        User recipient = getUserByUsername(request.getTargetUsername().trim());
        if (owner.getId().equals(recipient.getId())) {
            throw new AppException("You cannot share a file with yourself", HttpStatus.BAD_REQUEST);
        }

        // Upsert: update existing share permission or create a new grant
        FileShare share = fileShareRepository.findByFileIdAndSharedWithUserId(fileId, recipient.getId())
                .map(existing -> {
                    existing.setPermission(request.getPermission());
                    return existing;
                })
                .orElseGet(() -> FileShare.builder()
                        .file(userFile)
                        .sharedWithUser(recipient)
                        .permission(request.getPermission())
                        .build());

        if (userFile.getVisibility() == FileVisibility.PRIVATE) {
            userFile.setVisibility(FileVisibility.SHARED);
            userFileRepository.save(userFile);
        }

        FileShare saved = fileShareRepository.save(share);
        log.info("User '{}' shared file '{}' with '{}' (permission={})",
                ownerUsername, userFile.getFilename(), recipient.getUsername(), request.getPermission());
        return ShareSummary.fromEntity(saved);
    }

    /**
     * Revokes a recipient user's explicit access grant for a file.
     *
     * <p>
     * If the file's visibility is {@code SHARED} and no other shares remain, its
     * visibility
     * automatically reverts to {@code PRIVATE}.
     *
     * @param ownerUsername  username of the file owner
     * @param fileId         UUID of the file
     * @param targetUsername username of the recipient whose access is being revoked
     */
    @Transactional
    public void revokeShare(String ownerUsername, UUID fileId, String targetUsername) {
        User owner = getUserByUsername(ownerUsername);
        UserFile userFile = userFileRepository.findByIdAndUserId(fileId, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));

        User recipient = getUserByUsername(targetUsername.trim());
        fileShareRepository.deleteByFileIdAndSharedWithUserId(fileId, recipient.getId());
        fileShareRepository.flush();

        if (userFile.getVisibility() == FileVisibility.SHARED && !fileShareRepository.existsByFileId(fileId)) {
            userFile.setVisibility(FileVisibility.PRIVATE);
            userFileRepository.save(userFile);
        }

        log.info("User '{}' revoked share on file '{}' from '{}'",
                ownerUsername, userFile.getFilename(), recipient.getUsername());
    }

    /**
     * Lists all active share grants created for a specific owned file.
     *
     * @param ownerUsername username of the file owner
     * @param fileId        UUID of the file
     * @return list of {@link ShareSummary} grants on that file
     */
    @Transactional(readOnly = true)
    public List<ShareSummary> listFileShares(String ownerUsername, UUID fileId) {
        User owner = getUserByUsername(ownerUsername);
        userFileRepository.findByIdAndUserId(fileId, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));

        return fileShareRepository.findByFileId(fileId).stream()
                .map(ShareSummary::fromEntity)
                .toList();
    }

    /**
     * Lists all files explicitly shared with the authenticated user ("Shared With
     * Me").
     *
     * @param username username of the recipient user
     * @return list of {@link ShareSummary} items shared with the caller
     */
    @Transactional(readOnly = true)
    public List<ShareSummary> listSharedWithMe(String username) {
        User user = getUserByUsername(username);
        return fileShareRepository.findBySharedWithUserId(user.getId()).stream()
                .map(ShareSummary::fromEntity)
                .toList();
    }

    /**
     * Updates the visibility scope ({@code PRIVATE}, {@code PUBLIC}, or
     * {@code SHARED}) of an owned file.
     *
     * @param ownerUsername username of the file owner
     * @param fileId        UUID of the file
     * @param visibility    new {@link FileVisibility} level
     * @return updated {@link FileResponse} metadata
     */
    @Transactional
    public FileResponse updateVisibility(String ownerUsername, UUID fileId, FileVisibility visibility) {
        User owner = getUserByUsername(ownerUsername);
        UserFile userFile = userFileRepository.findByIdAndUserId(fileId, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));

        userFile.setVisibility(visibility);
        UserFile saved = userFileRepository.save(userFile);
        log.info("User '{}' updated visibility of file '{}' to {}", ownerUsername, saved.getFilename(), visibility);
        return FileResponse.fromEntity(saved);
    }

    /**
     * Downloads a file for an authenticated requester after verifying owner,
     * public, or {@code DOWNLOAD} share access.
     *
     * @param requesterUsername username of the authenticated requester
     * @param fileId            UUID of the target file
     * @return {@link FileDownload} carrying metadata and streamable
     *         {@link Resource}
     */
    @Transactional
    public FileDownload downloadSharedFile(String requesterUsername, UUID fileId) {
        User requester = getUserByUsername(requesterUsername);
        UserFile userFile = userFileRepository.findById(fileId)
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));

        boolean isOwner = userFile.getUser().getId().equals(requester.getId());
        boolean isPublic = userFile.getVisibility() == FileVisibility.PUBLIC;

        if (!isOwner && !isPublic) {
            FileShare share = fileShareRepository.findByFileIdAndSharedWithUserId(fileId, requester.getId())
                    .orElseThrow(() -> new AppException("You do not have permission to access this file",
                            HttpStatus.FORBIDDEN));

            if (share.getPermission() != SharePermission.DOWNLOAD) {
                throw new AppException("You only have READ permission; DOWNLOAD is not allowed",
                        HttpStatus.FORBIDDEN);
            }
        }

        userFile.incrementDownloadCount();
        userFile = userFileRepository.save(userFile);
        Resource resource = storageService.loadAsResource(userFile.getContent().getStoragePath());
        return new FileDownload(userFile, resource);
    }

    /**
     * Downloads a publicly visible file without requiring user authentication.
     *
     * @param fileId UUID of the public file
     * @return {@link FileDownload} carrying metadata and streamable
     *         {@link Resource}
     */
    @Transactional
    public FileDownload downloadPublicFile(UUID fileId) {
        UserFile userFile = userFileRepository.findById(fileId)
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));

        if (userFile.getVisibility() != FileVisibility.PUBLIC) {
            throw new AppException("This file is not publicly accessible", HttpStatus.FORBIDDEN);
        }

        userFile.incrementDownloadCount();
        userFile = userFileRepository.save(userFile);
        Resource resource = storageService.loadAsResource(userFile.getContent().getStoragePath());
        return new FileDownload(userFile, resource);
    }

    /**
     * Helper method loading a {@link User} entity by username.
     */
    private User getUserByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + username));
    }
}