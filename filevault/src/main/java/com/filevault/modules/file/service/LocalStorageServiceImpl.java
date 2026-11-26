package com.filevault.modules.file.service;

import com.filevault.common.exception.AppException;
import com.filevault.common.exception.InvalidFileException;
import com.filevault.common.exception.ResourceNotFoundException;
import com.filevault.config.StorageProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * Local filesystem implementation of {@link StorageService} for
 * Content-Addressable Storage (CAS).
 *
 * <p>
 * Stores physical file blobs inside the directory configured by
 * {@code filevault.storage.upload-dir} using a 2-level Git-style hash sharding
 * scheme
 * (e.g., {@code ab/cd/abcdef...}) to prevent single-directory filesystem
 * bottlenecks.
 *
 * <p>
 * Includes strict path-normalization checks on every operation to prevent
 * directory traversal attacks.
 */
@Slf4j
@Service
public class LocalStorageServiceImpl implements StorageService {

    /** Normalized absolute root directory where all CAS file blobs reside. */
    private final Path rootLocation;

    /**
     * Initializes the local storage root directory from application properties.
     *
     * @param storageProperties configuration properties providing {@code uploadDir}
     */
    public LocalStorageServiceImpl(StorageProperties storageProperties) {
        this.rootLocation = Paths.get(storageProperties.getStorage().getUploadDir())
                .toAbsolutePath()
                .normalize();
        try {
            Files.createDirectories(this.rootLocation);
            log.info("Initialized local CAS storage directory at: {}", this.rootLocation);
        } catch (IOException e) {
            throw new AppException("Could not initialize storage directory: " + this.rootLocation,
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Persists a binary stream into a 2-level sharded CAS directory based on its
     * SHA-256 hash.
     *
     * <p>
     * If a blob with the same hash already exists on disk, the write is skipped
     * safely
     * (idempotent CAS write).
     *
     * @param inputStream the raw binary stream of the file to write
     * @param sha256Hash  the 64-character hexadecimal SHA-256 digest
     * @return the relative sharded storage path (e.g., {@code "a9/4a/a94a8f..."})
     */
    @Override
    public String store(InputStream inputStream, String sha256Hash) {
        if (sha256Hash == null || sha256Hash.length() < 4) {
            throw new InvalidFileException("Invalid SHA-256 hash provided for storage");
        }

        // Build 2-level sharded relative path: ab/cd/abcdef...
        String subDir1 = sha256Hash.substring(0, 2);
        String subDir2 = sha256Hash.substring(2, 4);
        String relativePath = subDir1 + "/" + subDir2 + "/" + sha256Hash;

        Path targetPath = resolveSafePath(relativePath);

        try {
            // Create sharded parent directories if they don't exist yet
            Files.createDirectories(targetPath.getParent());

            // Skip writing if this exact content hash is already stored on disk
            if (!Files.exists(targetPath)) {
                Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
                log.debug("Persisted new CAS blob at: {}", relativePath);
            } else {
                log.debug("CAS blob already exists on disk at: {} — skipping write", relativePath);
            }

            return relativePath;
        } catch (IOException e) {
            log.error("Failed to store CAS blob at {}: {}", relativePath, e.getMessage());
            throw new AppException("Failed to store file content on disk", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Loads a physical CAS blob as a streamable {@link Resource}.
     *
     * @param storagePath the relative storage path stored in {@code FileContent}
     * @return a readable {@link Resource} handle for streaming downloads
     */
    @Override
    public Resource loadAsResource(String storagePath) {
        Path filePath = resolveSafePath(storagePath);
        try {
            Resource resource = new UrlResource(filePath.toUri());
            if (resource.exists() && resource.isReadable()) {
                return resource;
            }
            throw new ResourceNotFoundException("Stored file not found at path: " + storagePath);
        } catch (MalformedURLException e) {
            throw new InvalidFileException("Malformed storage path: " + storagePath);
        }
    }

    /**
     * Deletes a physical CAS blob from the local filesystem.
     *
     * @param storagePath the relative storage path of the blob to remove
     */
    @Override
    public void delete(String storagePath) {
        Path filePath = resolveSafePath(storagePath);
        try {
            boolean deleted = Files.deleteIfExists(filePath);
            if (deleted) {
                log.info("Deleted orphaned CAS blob at: {}", storagePath);
            }
        } catch (IOException e) {
            log.error("Failed to delete CAS blob at {}: {}", storagePath, e.getMessage());
            throw new AppException("Failed to delete file content from disk", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Checks whether a physical blob exists at the given relative storage path.
     *
     * @param storagePath the relative storage path to check
     * @return {@code true} if the file exists on disk; {@code false} otherwise
     */
    @Override
    public boolean exists(String storagePath) {
        Path filePath = resolveSafePath(storagePath);
        return Files.exists(filePath);
    }

    /**
     * Resolves and normalizes a relative storage path, verifying it remains
     * strictly
     * inside {@link #rootLocation} to prevent path-traversal attacks.
     *
     * @param storagePath the relative path to resolve
     * @return the validated, normalized absolute {@link Path}
     * @throws InvalidFileException if the path escapes the root storage directory
     */
    private Path resolveSafePath(String storagePath) {
        if (storagePath == null || storagePath.isBlank()) {
            throw new InvalidFileException("Storage path cannot be blank");
        }
        Path resolvedPath = this.rootLocation.resolve(storagePath).normalize();
        if (!resolvedPath.startsWith(this.rootLocation)) {
            throw new InvalidFileException("Security violation: cannot access path outside storage root");
        }
        return resolvedPath;
    }
}