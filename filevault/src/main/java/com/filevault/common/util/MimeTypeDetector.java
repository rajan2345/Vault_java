package com.filevault.common.util;

import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.stereotype.Component;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * Service component responsible for inspecting binary magic bytes to detect
 * true MIME types.
 *
 * <p>
 * Uses Apache Tika Core to inspect the leading byte signatures of file
 * payloads,
 * preventing file masquerading attacks (e.g. executables renamed with .pdf or
 * .jpg extensions).
 *
 * <p>
 * Registered as a Spring {@link Component} singleton so that the heavyweight
 * Apache Tika
 * configuration engine is initialized only once at application startup,
 * enabling subsequent
 * MIME detections to run in sub-millisecond time.
 */
@Slf4j
@Component
public class MimeTypeDetector {

    /**
     * Maximum byte read limit used when marking the stream for rewind.
     * 8192 bytes (8 KB) is more than sufficient for all known magic-byte file
     * signatures.
     */
    private static final int MARK_LIMIT_BYTES = 8192;

    /** The thread-safe Apache Tika detection engine instance. */
    private final Tika tika;

    /**
     * Initializes the Apache Tika detection engine.
     * Executed once by the Spring container during bean initialization.
     */
    public MimeTypeDetector() {
        this.tika = new Tika();
        log.info("Initialized Apache Tika MIME detection engine singleton.");
    }

    /**
     * Detects the canonical MIME type of an input stream by inspecting its magic
     * bytes.
     *
     * <p>
     * Safely marks and rewinds the stream using {@link InputStream#mark(int)} and
     * {@link InputStream#reset()}, ensuring that downstream consumers (such as
     * SHA-256
     * hashing and disk persistence) can still read the stream from byte position
     * zero.
     *
     * @param inputStream the open binary stream of the file
     * @param filename    the declared original filename (used by Tika as a
     *                    secondary hint)
     * @return the detected canonical MIME type string (e.g.,
     *         {@code "application/pdf"})
     * @throws IOException              if an I/O error occurs while reading or
     *                                  resetting the stream
     * @throws IllegalArgumentException if the input stream is null
     */
    public String detectMimeType(InputStream inputStream, String filename) throws IOException {
        if (inputStream == null) {
            throw new IllegalArgumentException("InputStream cannot be null for MIME type detection.");
        }

        // Ensure the stream supports marking and rewinding
        InputStream stream = inputStream.markSupported() ? inputStream : new BufferedInputStream(inputStream);
        stream.mark(MARK_LIMIT_BYTES);

        try {
            String detectedMime = tika.detect(stream, filename != null ? filename : "unknown");
            log.debug("Inspected magic bytes for file [{}]: detected MIME [{}]", filename, detectedMime);
            return detectedMime;
        } finally {
            // Rewind the stream back to the beginning so subsequent processors can read it
            stream.reset();
        }
    }

    /**
     * Convenience method to detect the MIME type of an in-memory byte array.
     *
     * @param data     the raw binary payload
     * @param filename the declared original filename
     * @return the detected canonical MIME type string
     * @throws IllegalArgumentException if the byte array is null
     */
    public String detectMimeType(byte[] data, String filename) {
        if (data == null) {
            throw new IllegalArgumentException("Byte array cannot be null for MIME type detection.");
        }
        return tika.detect(data, filename != null ? filename : "unknown");
    }

    /**
     * Validates whether a client-declared MIME type is consistent with the
     * binary-detected MIME type.
     *
     * <p>
     * Normalizes both types by stripping parameter suffixes (e.g.
     * {@code "; charset=utf-8"})
     * and handles common synonyms (e.g. {@code image/jpeg} vs {@code image/jpg}).
     *
     * @param declaredMime the MIME type reported by the client's HTTP header
     * @param actualMime   the true MIME type detected from the file's binary magic
     *                     bytes
     * @return {@code true} if the types are compatible; {@code false} if a mismatch
     *         or spoofing is detected
     */
    public boolean isMimeTypeConsistent(String declaredMime, String actualMime) {
        if (declaredMime == null || actualMime == null) {
            return false;
        }

        String normDeclared = normalizeMimeType(declaredMime);
        String normActual = normalizeMimeType(actualMime);

        // Direct case-insensitive match
        if (normDeclared.equalsIgnoreCase(normActual)) {
            return true;
        }

        // Handle common equivalent MIME aliases
        return isCompatibleAlias(normDeclared, normActual);
    }

    /**
     * Strips whitespace, parameters (like charset), and lowercases a MIME type
     * string.
     *
     * @param mimeType the raw MIME type string
     * @return clean, normalized base MIME type
     */
    private String normalizeMimeType(String mimeType) {
        String clean = mimeType.trim().toLowerCase(Locale.ROOT);
        int semicolonIndex = clean.indexOf(';');
        if (semicolonIndex != -1) {
            clean = clean.substring(0, semicolonIndex).trim();
        }
        return clean;
    }

    /**
     * Checks known interoperable MIME type aliases.
     */
    private boolean isCompatibleAlias(String type1, String type2) {
        // JPEG aliases
        if ((type1.equals("image/jpeg") && type2.equals("image/jpg"))
                || (type1.equals("image/jpg") && type2.equals("image/jpeg"))) {
            return true;
        }

        // ZIP / Office document compatibility
        if ((type1.equals("application/zip") && type2.equals("application/x-zip-compressed"))
                || (type1.equals("application/x-zip-compressed") && type2.equals("application/zip"))) {
            return true;
        }

        return false;
    }
}