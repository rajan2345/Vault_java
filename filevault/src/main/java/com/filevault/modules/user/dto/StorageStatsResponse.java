package com.filevault.modules.user.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

/**
 * Data Transfer Object (DTO) providing Content-Addressable Storage (CAS)
 * deduplication
 * metrics and disk savings statistics.
 *
 * <p>
 * Exposes the contrast between logical file volume (what users perceive as
 * stored) and
 * physical byte allocations on the host filesystem. Enables real-time
 * evaluation of
 * storage efficiency for both individual user dashboards and system-wide
 * administrative analytics.
 */
@Getter
@Builder
@Jacksonized
@AllArgsConstructor
public class StorageStatsResponse {

        /** Cumulative logical size in bytes of all user file references. */
        private final Long totalLogicalBytes;

        /** Actual physical bytes stored on disk across all unique content blobs. */
        private final Long totalPhysicalBytes;

        /** Bytes saved through SHA-256 Content-Addressable Storage deduplication. */
        private final Long totalSavedBytes;

        /**
         * Storage efficiency multiplier (e.g. 2.5 indicates 2.5x storage density),
         * rounded to two decimal places. Defaults to 1.0 when no files are stored.
         */
        private final Double deduplicationRatio;

        /**
         * Percentage of logical storage saved via deduplication (0.0% to 99.9%),
         * rounded to two decimal places.
         */
        private final Double savingsPercentage;

        /** Total count of logical user files registered in the system. */
        private final Long totalUserFilesCount;

        /** Total count of unique physical CAS blobs persisted on the storage volume. */
        private final Long totalUniqueFilesCount;

        /**
         * Static factory method computing derived deduplication statistics and ratio
         * metrics.
         *
         * <p>
         * Handles division-by-zero boundary conditions safely when storage volumes are
         * empty.
         *
         * @param logicalBytes     total cumulative size of logical file records
         * @param physicalBytes    actual physical disk space consumed
         * @param userFilesCount   number of user file references
         * @param uniqueFilesCount number of unique physical content blobs
         * @return a populated {@link StorageStatsResponse} instance
         */
        public static StorageStatsResponse of(
                        long logicalBytes,
                        long physicalBytes,
                        long userFilesCount,
                        long uniqueFilesCount) {

                long savedBytes = Math.max(0L, logicalBytes - physicalBytes);

                double ratio = (physicalBytes > 0)
                                ? Math.round(((double) logicalBytes / physicalBytes) * 100.0) / 100.0
                                : (logicalBytes > 0 ? (double) logicalBytes : 1.0);

                double percentage = (logicalBytes > 0)
                                ? Math.round(((double) savedBytes / logicalBytes) * 10000.0) / 100.0
                                : 0.0;

                return StorageStatsResponse.builder()
                                .totalLogicalBytes(logicalBytes)
                                .totalPhysicalBytes(physicalBytes)
                                .totalSavedBytes(savedBytes)
                                .deduplicationRatio(ratio)
                                .savingsPercentage(percentage)
                                .totalUserFilesCount(userFilesCount)
                                .totalUniqueFilesCount(uniqueFilesCount)
                                .build();
        }
}