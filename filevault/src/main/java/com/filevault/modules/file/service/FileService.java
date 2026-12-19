package com.filevault.modules.file.service;

import com.filevault.common.exception.AppException;
import com.filevault.common.exception.InvalidFileException;
import com.filevault.common.exception.ResourceNotFoundException;
import com.filevault.common.exception.StorageQuotaExceededException;
import com.filevault.common.util.HashUtils;
import com.filevault.common.util.MimeTypeDetector;
import com.filevault.modules.file.dto.CreateFolderRequest;
import com.filevault.modules.file.dto.FileResponse;
import com.filevault.modules.file.dto.FileSearchCriteria;
import com.filevault.modules.file.dto.UploadResponse;
import com.filevault.modules.file.entity.FileContent;
import com.filevault.modules.file.entity.FileVisibility;
import com.filevault.modules.file.entity.Folder;
import com.filevault.modules.file.entity.UserFile;
import com.filevault.modules.file.repository.FileContentRepository;
import com.filevault.modules.file.repository.FolderRepository;
import com.filevault.modules.file.repository.UserFileRepository;
import com.filevault.modules.file.repository.UserFileSpecification;
import com.filevault.modules.user.dto.StorageStatsResponse;
import com.filevault.modules.user.entity.User;
import com.filevault.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import com.filevault.modules.audit.service.AuditService;
import com.filevault.modules.file.entity.IdempotencyKey;
import com.filevault.modules.file.repository.IdempotencyKeyRepository;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Core business service orchestrating Secure File Vault operations.
 *
 * <p>
 * Coordinates user quota enforcement, Apache Tika magic-byte MIME verification,
 * streaming SHA-256 Content-Addressable Storage (CAS) deduplication,
 * reference-counted
 * deletion, hierarchical folder management, and dynamic multi-criteria file
 * search.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileService {

    /** Repository for querying user accounts and updating used storage quotas. */
    private final UserRepository userRepository;

    /**
     * Repository for logical user file metadata and dynamic Specification queries.
     */
    private final UserFileRepository userFileRepository;

    /** Repository for physical deduplicated CAS blobs indexed by SHA-256 hash. */
    private final FileContentRepository fileContentRepository;

    /** Repository for hierarchical user folder management. */
    private final FolderRepository folderRepository;

    /**
     * Storage abstraction for persisting, loading, and deleting physical file
     * blobs.
     */
    private final StorageService storageService;

    /** Apache Tika magic-byte detector for verifying true binary MIME types. */
    private final MimeTypeDetector mimeTypeDetector;

    /** Asynchronous audit logging service recording upload and deletion events. */
    private final AuditService auditService;

    /**
     * Repository for storing and looking up per-user upload Idempotency-Key
     * records.
     */
    private final IdempotencyKeyRepository idempotencyKeyRepository;

    /**
     * Immutable data carrier bundling file metadata and its streamable
     * {@link Resource} for downloads.
     *
     * @param metadata the logical {@link UserFile} metadata
     * @param resource the streamable physical {@link Resource} handle
     */
    public record FileDownload(UserFile metadata, Resource resource) {
    }

    /**
     * Immutable data carrier representing sanitized virtual folder metadata.
     *
     * @param id        unique identifier of the folder
     * @param name      human-readable directory name
     * @param parentId  optional parent folder UUID ({@code null} for root folders)
     * @param createdAt timestamp when the folder was created
     */
    public record FolderSummary(UUID id, String name, UUID parentId, Instant createdAt) {
    }

    /**
     * Convenience overload for uploading without an {@code Idempotency-Key} header.
     */
    @Transactional
    public UploadResponse uploadFile(String username, MultipartFile file, UUID folderId) {
        return uploadFile(username, file, folderId, null);
    }

    /**
     * Uploads a file to the user's vault with quota validation, magic-byte MIME
     * inspection,
     * and Content-Addressable Storage (CAS) deduplication.
     *
     * @param username the authenticated username from the security context
     * @param file     the uploaded multipart file payload
     * @param folderId optional target folder UUID ({@code null} places file in
     *                 root)
     * @return an {@link UploadResponse} containing file metadata and deduplication
     *         savings
     */
    @Transactional
    public UploadResponse uploadFile(String username, MultipartFile file, UUID folderId, String idempotencyKey) {
        if (file == null || file.isEmpty()) {
            throw new InvalidFileException("Cannot upload an empty file");
        }

        // Clean and validate original filename against path-traversal characters
        String rawName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "unnamed_file";
        String filename = StringUtils.cleanPath(rawName);
        if (filename.contains("..")) {
            throw new InvalidFileException("Filename contains invalid path sequence: " + filename);
        }

        User user = getUserByUsername(username);

        // 0. Check Idempotency-Key first so network retries return the original
        // response safely
        String normalizedKey = StringUtils.hasText(idempotencyKey) ? idempotencyKey.trim() : null;
        if (normalizedKey != null) {
            Optional<IdempotencyKey> existingKey = idempotencyKeyRepository.findByUserIdAndIdempotencyKey(user.getId(),
                    normalizedKey);
            if (existingKey.isPresent()) {
                IdempotencyKey keyRecord = existingKey.get();
                log.info("Idempotency-Key hit '{}' for user '{}' -- returning original file {}", normalizedKey,
                        username, keyRecord.getFile().getId());
                return UploadResponse.of(keyRecord.getFile(), keyRecord.isDeduplicated());
            }
        }

        long fileSize = file.getSize();

        // 1. Enforce storage quota before reading or writing file bytes
        if (user.getUsedStorageBytes() + fileSize > user.getStorageQuotaBytes()) {
            throw new StorageQuotaExceededException(
                    user.getStorageQuotaBytes(), user.getUsedStorageBytes(), fileSize);
        }

        // 2. Resolve optional parent folder and check for duplicate filenames
        Folder targetFolder = resolveTargetFolder(user.getId(), folderId);
        validateUniqueFilename(user.getId(), folderId, filename);

        // 3. Detect actual MIME type via magic bytes and calculate streaming SHA-256
        // hash
        String declaredMime = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
        String actualMime;
        String sha256Hash;

        try {
            try (InputStream mimeStream = new BufferedInputStream(file.getInputStream())) {
                actualMime = mimeTypeDetector.detectMimeType(mimeStream, filename);
            }
            try (InputStream hashStream = file.getInputStream()) {
                sha256Hash = HashUtils.calculateSha256(hashStream);
            }
        } catch (IOException e) {
            log.error("Failed to process uploaded file stream for '{}': {}", filename, e.getMessage());
            throw new InvalidFileException("Failed to read uploaded file stream");
        }

        // // 4. Perform CAS deduplication lookup by SHA-256 hash
        // Optional<FileContent> existingContent =
        // fileContentRepository.findBySha256Hash(sha256Hash);
        // boolean deduplicated;
        // FileContent content;

        // if (existingContent.isPresent()) {
        // // Duplicate content found: increment reference count, skip disk write!
        // deduplicated = true;
        // content = existingContent.get();
        // content.incrementRefCount();
        // content = fileContentRepository.save(content);
        // log.info("CAS deduplication hit for hash {} (refCount={}) — 0 bytes written
        // to disk",
        // sha256Hash, content.getReferenceCount());
        // } else {
        // // Unique content: persist physical blob via StorageService and record
        // // FileContent
        // deduplicated = false;
        // String storagePath;
        // try (InputStream storeStream = file.getInputStream()) {
        // storagePath = storageService.store(storeStream, sha256Hash);
        // } catch (IOException e) {
        // throw new AppException("Failed to read file stream for storage",
        // HttpStatus.INTERNAL_SERVER_ERROR);
        // }

        // content = FileContent.builder()
        // .sha256Hash(sha256Hash)
        // .fileSizeBytes(fileSize)
        // .storagePath(storagePath)
        // .referenceCount(1)
        // .build();
        // content = fileContentRepository.save(content);
        // }

        // 4. Atomic PostgreSQL UPSERT(eliminates concurrent insert crashes & lost
        // updates)
        String exprectedStoragePath = sha256Hash.substring(0, 2) + "/" + sha256Hash.substring(2, 4) + "/" + sha256Hash;
        Integer refCount = fileContentRepository.upsertAndReturnRefCount(UUID.randomUUID(), sha256Hash, fileSize,
                exprectedStoragePath);
        boolean deduplicated = refCount != null && refCount > 1;

        if (!deduplicated) {
            try (InputStream storeStream = file.getInputStream()) {
                storageService.store(storeStream, sha256Hash);
            } catch (IOException e) {
                throw new AppException("Failed to read file stream for storage", HttpStatus.INTERNAL_SERVER_ERROR);
            }
        } else {
            log.info("CAS deduplication hit for hash {} (refCount={})-0 bytes written to disk", sha256Hash, refCount);
        }
        FileContent content = fileContentRepository.findBySha256Hash(sha256Hash).orElseThrow(
                () -> new AppException("Failed to load CAS content after upsert", HttpStatus.INTERNAL_SERVER_ERROR));

        // 5. Persist logical UserFile record and update user's consumed quota
        UserFile userFile = UserFile.builder()
                .user(user)
                .content(content)
                .folder(targetFolder)
                .filename(filename)
                .declaredMimeType(declaredMime)
                .actualMimeType(actualMime)
                .fileSizeBytes(fileSize)
                .visibility(FileVisibility.PRIVATE)
                .downloadCount(0L)
                .build();

        UserFile savedFile = userFileRepository.save(userFile);
        user.setUsedStorageBytes(user.getUsedStorageBytes() + fileSize);
        userRepository.save(user);

        // 6. Save Idempotency-Key inside the same transaction if provided
        if (normalizedKey != null) {
            idempotencyKeyRepository.save(IdempotencyKey.builder()
                    .user(user)
                    .idempotencyKey(normalizedKey)
                    .file(savedFile)
                    .deduplicated(deduplicated)
                    .build());
        }

        log.info("User '{}' uploaded '{}' ({} bytes, deduplicated={})",
                username, filename, fileSize, deduplicated);

        auditService.logEvent(
                user.getId(),
                "FILE_UPLOAD",
                savedFile.getId(),
                "Uploaded '" + filename + "' (" + fileSize + " bytes, deduplicated=" + deduplicated + ")",
                null);
        return UploadResponse.of(savedFile, deduplicated);
    }

    /**
     * Loads a user's file for streaming download and atomically increments its
     * download counter.
     *
     * @param username the authenticated username
     * @param fileId   the UUID of the logical file to download
     * @return a {@link FileDownload} containing metadata and a streamable
     *         {@link Resource}
     */
    @Transactional
    public FileDownload downloadFile(String username, UUID fileId) {
        User user = getUserByUsername(username);
        UserFile userFile = userFileRepository.findByIdAndUserId(fileId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));

        userFile.incrementDownloadCount();
        userFile = userFileRepository.save(userFile);

        Resource resource = storageService.loadAsResource(userFile.getContent().getStoragePath());
        return new FileDownload(userFile, resource);
    }

    /**
     * Retrieves sanitized metadata for a single file owned by the authenticated
     * user.
     *
     * @param username the authenticated username
     * @param fileId   the UUID of the target file
     * @return the {@link FileResponse} metadata DTO
     */
    @Transactional(readOnly = true)
    public FileResponse getFileMetadata(String username, UUID fileId) {
        User user = getUserByUsername(username);
        UserFile userFile = userFileRepository.findByIdAndUserId(fileId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));
        return FileResponse.fromEntity(userFile);
    }

    /**
     * Lists all files inside a specific folder (or root directory when
     * {@code folderId} is {@code null}).
     *
     * @param username the authenticated username
     * @param folderId optional folder UUID ({@code null} lists root-level files)
     * @return list of {@link FileResponse} DTOs inside the directory
     */
    @Transactional(readOnly = true)
    public List<FileResponse> listFiles(String username, UUID folderId) {
        User user = getUserByUsername(username);
        List<UserFile> files;

        if (folderId == null) {
            files = userFileRepository.findByUserIdAndFolderIsNull(user.getId());
        } else {
            resolveTargetFolder(user.getId(), folderId);
            files = userFileRepository.findByUserIdAndFolderId(user.getId(), folderId);
        }

        return files.stream().map(FileResponse::fromEntity).toList();
    }

    /**
     * Performs dynamic multi-criteria search across the user's files with
     * pagination.
     *
     * @param username the authenticated username
     * @param criteria optional search filters (filename, MIME type, size range,
     *                 dates, etc.)
     * @param pageable pagination and sorting configuration
     * @return a {@link Page} of matching {@link FileResponse} DTOs
     */
    @Transactional(readOnly = true)
    public Page<FileResponse> searchFiles(String username, FileSearchCriteria criteria, Pageable pageable) {
        User user = getUserByUsername(username);
        Specification<UserFile> spec = UserFileSpecification.withFilters(
                user.getId(),
                criteria.getFilename(),
                criteria.getMimeType(),
                criteria.getVisibility(),
                criteria.getFolderId(),
                criteria.getMinSize(),
                criteria.getMaxSize(),
                criteria.getCreatedAfter(),
                criteria.getCreatedBefore());
        return userFileRepository.findAll(spec, pageable).map(FileResponse::fromEntity);
    }

    /**
     * Deletes a logical user file, refunds the user's storage quota, and prunes the
     * underlying
     * physical CAS blob from disk only if no other user references remain.
     *
     * @param username the authenticated username
     * @param fileId   the UUID of the file to delete
     */
    @Transactional
    public void deleteFile(String username, UUID fileId) {
        User user = getUserByUsername(username);
        UserFile userFile = userFileRepository.findByIdAndUserId(fileId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("File not found with id: " + fileId));

        UUID contentId = userFile.getContent().getId();
        FileContent content = fileContentRepository.findByIdForUpdate(contentId)
                .orElseThrow(() -> new ResourceNotFoundException("File content not found: " + contentId));
        long fileSize = userFile.getFileSizeBytes();

        String deletedFilename = userFile.getFilename();

        // Remove logical reference first and flush to satisfy ON DELETE RESTRICT on
        // file_contents
        userFileRepository.delete(userFile);
        userFileRepository.flush();

        // Refund user's logical storage quota
        user.setUsedStorageBytes(Math.max(0L, user.getUsedStorageBytes() - fileSize));
        userRepository.save(user);

        // Decrement CAS reference count and delete physical blob only when count
        // reaches 0
        content.decrementRefCount();
        if (content.getReferenceCount() == 0) {
            String storagePath = content.getStoragePath();
            fileContentRepository.delete(content);
            storageService.delete(storagePath);
            log.info("Deleted orphaned CAS content and physical blob at '{}'", storagePath);
        } else {
            fileContentRepository.save(content);
            log.info("Decremented CAS reference count for hash {} to {}",
                    content.getSha256Hash(), content.getReferenceCount());
        }
        auditService.logEvent(
                user.getId(),
                "FILE_DELETE",
                fileId,
                "Deleted '" + deletedFilename + "' (physicalPurged=" + (content.getReferenceCount() == 0) + ")",
                null);
    }

    /**
     * Creates a new virtual folder in the user's vault.
     *
     * @param username the authenticated username
     * @param request  validated folder creation request containing name and
     *                 optional parentId
     * @return a {@link FolderSummary} representing the newly created folder
     */
    @Transactional
    public FolderSummary createFolder(String username, CreateFolderRequest request) {
        User user = getUserByUsername(username);
        String folderName = request.getName().trim();
        UUID parentId = request.getParentId();

        Folder parent = resolveTargetFolder(user.getId(), parentId);

        boolean duplicateExists = (parentId == null)
                ? folderRepository.existsByUserIdAndParentIsNullAndName(user.getId(), folderName)
                : folderRepository.existsByUserIdAndParentIdAndName(user.getId(), parentId, folderName);

        if (duplicateExists) {
            throw new AppException("Folder '" + folderName + "' already exists in this directory",
                    HttpStatus.CONFLICT);
        }

        Folder folder = Folder.builder()
                .user(user)
                .name(folderName)
                .parent(parent)
                .build();

        Folder saved = folderRepository.save(folder);
        return new FolderSummary(
                saved.getId(),
                saved.getName(),
                saved.getParent() != null ? saved.getParent().getId() : null,
                saved.getCreatedAt());
    }

    /**
     * Lists direct child folders under a parent directory (or root folders if
     * {@code parentId} is {@code null}).
     *
     * @param username the authenticated username
     * @param parentId optional parent folder UUID ({@code null} lists root folders)
     * @return alphabetically sorted list of {@link FolderSummary} items
     */
    @Transactional(readOnly = true)
    public List<FolderSummary> listFolders(String username, UUID parentId) {
        User user = getUserByUsername(username);
        List<Folder> folders;

        if (parentId == null) {
            folders = folderRepository.findByUserIdAndParentIsNullOrderByNameAsc(user.getId());
        } else {
            resolveTargetFolder(user.getId(), parentId);
            folders = folderRepository.findByUserIdAndParentIdOrderByNameAsc(user.getId(), parentId);
        }

        return folders.stream()
                .map(f -> new FolderSummary(
                        f.getId(),
                        f.getName(),
                        f.getParent() != null ? f.getParent().getId() : null,
                        f.getCreatedAt()))
                .toList();
    }

    /**
     * Computes Content-Addressable Storage deduplication statistics across the
     * vault.
     *
     * @param username the authenticated username (for user-level logical file
     *                 counts)
     * @return {@link StorageStatsResponse} with logical vs. physical byte metrics
     */
    @Transactional(readOnly = true)
    public StorageStatsResponse getStorageStats(String username) {
        User user = getUserByUsername(username);
        long logicalBytes = userFileRepository.sumFileSizeBytesByUserId(user.getId());
        long userFilesCount = userFileRepository.countByUserId(user.getId());
        long physicalBytes = fileContentRepository.getTotalPhysicalStorageBytes();
        long uniqueFilesCount = fileContentRepository.count();

        return StorageStatsResponse.of(logicalBytes, physicalBytes, userFilesCount, uniqueFilesCount);
    }

    /**
     * Helper method loading the authenticated {@link User} entity.
     */
    private User getUserByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + username));
    }

    /**
     * Helper method resolving and verifying ownership of an optional target folder.
     */
    private Folder resolveTargetFolder(UUID userId, UUID folderId) {
        if (folderId == null) {
            return null;
        }
        return folderRepository.findByIdAndUserId(folderId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Folder not found with id: " + folderId));
    }

    /**
     * Helper method preventing duplicate filenames inside the same directory.
     */
    private void validateUniqueFilename(UUID userId, UUID folderId, String filename) {
        boolean exists = (folderId == null)
                ? userFileRepository.existsByUserIdAndFolderIsNullAndFilename(userId, filename)
                : userFileRepository.existsByUserIdAndFolderIdAndFilename(userId, folderId, filename);

        if (exists) {
            throw new AppException("A file named '" + filename + "' already exists in this directory",
                    HttpStatus.CONFLICT);
        }
    }
}