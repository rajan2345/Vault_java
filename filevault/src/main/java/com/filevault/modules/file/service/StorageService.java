package com.filevault.modules.file.service;

import org.springframework.core.io.Resource;

import java.io.InputStream;

/**
 * Abstraction layer for physical Content-Addressable Storage (CAS) operations.
 *
 * <p>
 * Decouples core file-vault business logic from the underlying storage medium
 * (Dependency Inversion Principle). Today implemented via local disk storage
 * ({@code LocalStorageServiceImpl}), and easily swappable in the future for
 * cloud
 * object stores such as AWS S3 or Google Cloud Storage without altering service
 * logic.
 */
public interface StorageService {

    /**
     * Persists a binary file stream to physical storage under a CAS path derived
     * from its SHA-256 hash.
     *
     * <p>
     * Implementations should store files in sharded subdirectories (e.g.,
     * {@code ab/cd/abcdef...})
     * to prevent single-directory filesystem bottlenecks.
     *
     * @param inputStream the raw binary stream of the file to write
     * @param sha256Hash  the 64-character hexadecimal SHA-256 digest identifying
     *                    the content
     * @return the relative storage path where the physical blob was persisted
     */
    String store(InputStream inputStream, String sha256Hash);

    /**
     * Loads a persisted physical blob as a streamable Spring {@link Resource}.
     *
     * <p>
     * Returning {@link Resource} enables Spring MVC to stream bytes incrementally
     * over HTTP
     * without loading the entire file into JVM memory.
     *
     * @param storagePath the relative storage path recorded in {@code FileContent}
     * @return a readable {@link Resource} handle pointing to the physical blob
     */
    Resource loadAsResource(String storagePath);

    /**
     * Permanently removes a physical blob from storage.
     *
     * <p>
     * Should only be invoked when the corresponding {@code FileContent} record's
     * {@code referenceCount} reaches zero.
     *
     * @param storagePath the relative storage path of the blob to delete
     */
    void delete(String storagePath);

    /**
     * Checks whether a physical blob currently exists at the specified storage
     * path.
     *
     * @param storagePath the relative storage path to verify
     * @return {@code true} if the file exists on the underlying storage medium;
     *         {@code false} otherwise
     */
    boolean exists(String storagePath);
}