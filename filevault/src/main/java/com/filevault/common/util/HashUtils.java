package com.filevault.common.util;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Utility class for cryptographic hashing operations in the Content-Addressable
 * Storage (CAS) engine.
 *
 * <p>
 * Provides streaming SHA-256 calculation to compute unique 64-character hex
 * digests
 * for deduplication without buffering entire large files into Java heap memory.
 * Also provides validation helpers to verify SHA-256 hash string formatting.
 */
public final class HashUtils {

    /** Standard cryptographic algorithm name for SHA-256. */
    private static final String HASH_ALGORITHM = "SHA-256";

    /**
     * Stream read buffer size in bytes (8 KB chunk size ensures low heap
     * allocation).
     */
    private static final int BUFFER_SIZE = 8192;

    /**
     * Pre-compiled regular expression validating 64-character lowercase hexadecimal
     * strings.
     */
    private static final Pattern SHA256_PATTERN = Pattern.compile("^[a-fA-F0-9]{64}$");

    /**
     * Private constructor to prevent direct instantiation of this utility class.
     *
     * @throws UnsupportedOperationException if called via reflection
     */
    private HashUtils() {
        throw new UnsupportedOperationException("HashUtils is a utility class and cannot be instantiated.");
    }

    /**
     * Calculates the SHA-256 checksum of an incoming data stream in 8 KB chunks.
     *
     * <p>
     * Streams the binary payload directly into {@link MessageDigest} so that
     * large files (up to 50 MB) can be fingerprinted with constant O(1) memory
     * overhead.
     *
     * @param inputStream the open binary stream to read and hash
     * @return a 64-character lowercase hexadecimal SHA-256 checksum string
     * @throws IOException              if an I/O error occurs while reading the
     *                                  stream
     * @throws IllegalArgumentException if the provided stream is null
     */
    public static String calculateSha256(InputStream inputStream) throws IOException {
        if (inputStream == null) {
            throw new IllegalArgumentException("InputStream cannot be null for SHA-256 calculation.");
        }

        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            byte[] buffer = new byte[BUFFER_SIZE];
            int bytesRead;

            while ((bytesRead = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
            }

            byte[] hashBytes = digest.digest();
            return HexFormat.of().formatHex(hashBytes);

        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is guaranteed to be present in all Java Standard Edition
            // implementations
            throw new IllegalStateException("Standard SHA-256 algorithm not available in the JVM environment.", e);
        }
    }

    /**
     * Convenience method to calculate the SHA-256 checksum of an in-memory byte
     * array.
     *
     * @param data the raw binary payload to hash
     * @return a 64-character lowercase hexadecimal SHA-256 checksum string
     * @throws IllegalArgumentException if the provided byte array is null
     */
    public static String calculateSha256(byte[] data) {
        if (data == null) {
            throw new IllegalArgumentException("Byte array cannot be null for SHA-256 calculation.");
        }

        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            byte[] hashBytes = digest.digest(data);
            return HexFormat.of().formatHex(hashBytes);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Standard SHA-256 algorithm not available in the JVM environment.", e);
        }
    }

    /**
     * Validates whether a given string is a syntactically valid 64-character
     * hexadecimal SHA-256 checksum.
     *
     * @param hash the hash string to validate
     * @return {@code true} if the hash contains exactly 64 hexadecimal characters;
     *         {@code false} otherwise
     */
    public static boolean isValidSha256(String hash) {
        if (hash == null || hash.isBlank()) {
            return false;
        }
        return SHA256_PATTERN.matcher(hash).matches();
    }
}