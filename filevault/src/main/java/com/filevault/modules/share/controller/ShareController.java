package com.filevault.modules.share.controller;

import com.filevault.common.dto.ApiResponse;
import com.filevault.modules.file.dto.FileResponse;
import com.filevault.modules.file.entity.FileVisibility;
import com.filevault.modules.file.service.FileService.FileDownload;
import com.filevault.modules.share.dto.ShareRequest;
import com.filevault.modules.share.service.ShareService;
import com.filevault.modules.share.service.ShareService.ShareSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.HttpRange;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.http.CacheControl;
import org.springframework.web.context.request.ServletWebRequest;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * REST controller exposing file sharing, access-control, and public download
 * endpoints.
 *
 * <p>
 * Mounted at {@code /api/v1/shares}. Protected endpoints require a valid Bearer
 * JWT,
 * whereas {@code GET /api/v1/shares/public/{fileId}/download} is publicly
 * accessible
 * for files marked {@link FileVisibility#PUBLIC}.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/shares")
@RequiredArgsConstructor
@Tag(name = "File Sharing", description = "Endpoints for sharing files with users, managing visibility, and public downloads")
public class ShareController {

    /**
     * Maximum byte slice (1 MB) served per HTTP 206 Partial Content response when
     * streaming audio/video previews with Range headers.
     */
    private static final long PREVIEW_CHUNK_SIZE_BYTES = 1024L * 1024L;

    /**
     * Service orchestrating share grants, revocations, visibility, and
     * access-checked downloads.
     */
    private final ShareService shareService;

    /**
     * Shares an owned file with another registered user under {@code READ} or
     * {@code DOWNLOAD} permission.
     *
     * @param fileId         UUID of the file to share
     * @param request        validated share payload containing
     *                       {@code targetUsername} and {@code permission}
     * @param authentication active Spring Security principal (must be the file
     *                       owner)
     * @return HTTP 201 Created wrapping {@link ShareSummary}
     */
    @PostMapping("/{fileId}")
    @Operation(summary = "Share file with a user", description = "Grants or updates READ/DOWNLOAD permission for another registered user.", security = @SecurityRequirement(name = "BearerAuth"))
    public ResponseEntity<ApiResponse<ShareSummary>> shareFile(
            @PathVariable UUID fileId,
            @Valid @RequestBody ShareRequest request,
            Authentication authentication) {
        ShareSummary summary = shareService.shareWithUser(authentication.getName(), fileId, request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(summary, "File shared successfully"));
    }

    /**
     * Revokes a recipient user's explicit access grant for an owned file.
     *
     * @param fileId         UUID of the shared file
     * @param targetUsername username of the recipient whose access is being revoked
     * @param authentication active Spring Security principal (must be the file
     *                       owner)
     * @return HTTP 200 OK confirming share revocation
     */
    @DeleteMapping("/{fileId}")
    @Operation(summary = "Revoke file share", description = "Removes a user's share grant and reverts visibility to PRIVATE if no shares remain.", security = @SecurityRequirement(name = "BearerAuth"))
    public ResponseEntity<ApiResponse<Void>> revokeShare(
            @PathVariable UUID fileId,
            @RequestParam String targetUsername,
            Authentication authentication) {
        shareService.revokeShare(authentication.getName(), fileId, targetUsername);
        return ResponseEntity.ok(ApiResponse.success(null, "File share revoked successfully"));
    }

    /**
     * Lists all active share grants created for a specific owned file.
     *
     * @param fileId         UUID of the file
     * @param authentication active Spring Security principal (must be the file
     *                       owner)
     * @return HTTP 200 OK wrapping a list of {@link ShareSummary} records
     */
    @GetMapping("/{fileId}")
    @Operation(summary = "List shares for a file", description = "Lists all users currently granted access to an owned file.", security = @SecurityRequirement(name = "BearerAuth"))
    public ResponseEntity<ApiResponse<List<ShareSummary>>> listFileShares(
            @PathVariable UUID fileId,
            Authentication authentication) {
        List<ShareSummary> shares = shareService.listFileShares(authentication.getName(), fileId);
        return ResponseEntity.ok(ApiResponse.success(shares, "File shares retrieved successfully"));
    }

    /**
     * Lists all files explicitly shared with the currently authenticated user.
     *
     * @param authentication active Spring Security principal
     * @return HTTP 200 OK wrapping {@link ShareSummary} items shared with the
     *         caller
     */
    @GetMapping("/shared-with-me")
    @Operation(summary = "List files shared with me", description = "Returns all files that other users have explicitly shared with the authenticated user.", security = @SecurityRequirement(name = "BearerAuth"))
    public ResponseEntity<ApiResponse<List<ShareSummary>>> listSharedWithMe(Authentication authentication) {
        List<ShareSummary> shares = shareService.listSharedWithMe(authentication.getName());
        return ResponseEntity.ok(ApiResponse.success(shares, "Shared files retrieved successfully"));
    }

    /**
     * Updates the visibility scope ({@code PRIVATE}, {@code PUBLIC}, or
     * {@code SHARED}) of an owned file.
     *
     * @param fileId         UUID of the file
     * @param visibility     new {@link FileVisibility} scope
     * @param authentication active Spring Security principal (must be the file
     *                       owner)
     * @return HTTP 200 OK wrapping the updated {@link FileResponse}
     */
    @PatchMapping("/{fileId}/visibility")
    @Operation(summary = "Update file visibility", description = "Changes a file's visibility between PRIVATE, PUBLIC, and SHARED.", security = @SecurityRequirement(name = "BearerAuth"))
    public ResponseEntity<ApiResponse<FileResponse>> updateVisibility(
            @PathVariable UUID fileId,
            @RequestParam FileVisibility visibility,
            Authentication authentication) {
        FileResponse response = shareService.updateVisibility(authentication.getName(), fileId, visibility);
        return ResponseEntity.ok(ApiResponse.success(response, "File visibility updated successfully"));
    }

    /**
     * Streams a file inline for view-only preview (supporting images, GIFs, PDFs,
     * text, audio, and video) without incrementing {@code downloadCount}.
     *
     * <p>
     * Supports HTTP {@code Range} requests ({@code 206 Partial Content}) via
     * {@link ResourceRegion} for smooth audio/video seeking.
     *
     * @param fileId         UUID of the file to preview
     * @param requestHeaders incoming HTTP headers (used to inspect optional
     *                       {@code Range})
     * @param authentication active Spring Security principal
     * @return HTTP {@code 200 OK} ({@link Resource}) or {@code 206 Partial Content}
     *         ({@link ResourceRegion})
     */
    @GetMapping("/{fileId}/preview")
    @Operation(summary = "Preview a file inline (view-only)", description = "Streams safe media inline for the owner, PUBLIC files, or READ/DOWNLOAD shares. Support Range seeking for audio/video.", security = @SecurityRequirement(name = "BearerAuth"))
    public ResponseEntity<?> previewSharedFile(
            @PathVariable UUID fileId,
            @RequestHeader HttpHeaders requestHeaders,
            Authentication authentication) {
        FileDownload preview = shareService.previewSharedFile(authentication.getName(), fileId);
        return buildPreviewResponse(preview, requestHeaders);
    }

    /**
     * Streams a shared file for download after verifying owner, public, or
     * {@code DOWNLOAD} share permission.
     *
     * @param fileId         UUID of the file to download
     * @param authentication active Spring Security principal
     * @return HTTP 200 OK streaming the raw {@link Resource} bytes
     */
    @GetMapping("/{fileId}/download")
    @Operation(summary = "Download a shared file", description = "Allows downloading if the caller is the owner, the file is PUBLIC, or has DOWNLOAD share permission.", security = @SecurityRequirement(name = "BearerAuth"))
    public ResponseEntity<Resource> downloadSharedFile(
            @PathVariable UUID fileId,
            Authentication authentication) {
        FileDownload download = shareService.downloadSharedFile(authentication.getName(), fileId);
        return buildDownloadResponse(download);
    }

    /**
     * Publicly downloads a file marked {@link FileVisibility#PUBLIC} without
     * requiring authentication, using HTTP conditional caching ({@code ETag} /
     * {@code 304 Not Modified}) and {@code immutable} CDN cache headers.
     *
     * <p>
     * Because Content-Addressable Storage (CAS) blobs are immutable under their
     * SHA-256 hash, returning that hash as a strong {@code ETag} lets browsers and
     * CDNs skip re-downloading unchanged files when {@code If-None-Match} matches.
     *
     * @param fileId     UUID of the public file
     * @param webRequest Spring web request wrapper used to inspect
     *                   {@code If-None-Match}
     * @return HTTP {@code 304 Not Modified} (empty body) if the client's cached
     *         ETag
     *         matches, or {@code 200 OK} streaming the raw {@link Resource} bytes
     */
    @GetMapping("/public/{fileId}/download")
    @Operation(summary = "Public file download", description = "Streams a PUBLIC file with ETag / 304 Not Modified conditional caching and immutable CDN headers.")
    public ResponseEntity<Resource> downloadPublicFile(
            @PathVariable UUID fileId,
            ServletWebRequest webRequest) {
        log.info("HTTP GET /api/v1/shares/public/{}/download (anonymous public request)", fileId);
        FileDownload download = shareService.downloadPublicFile(fileId);

        // Use the immutable CAS SHA-256 digest as a strong HTTP ETag fingerprint
        String eTag = download.metadata().getContent().getSha256Hash();

        // Safe to cache publicly for 1 year because CAS content at this hash never
        // mutates
        CacheControl cacheControl = CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable();

        // Short-circuit with 304 Not Modified (0 body bytes) if client's If-None-Match
        // matches
        if (webRequest.checkNotModified(eTag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(cacheControl)
                    .eTag(eTag)
                    .build();
        }

        // First-time or cache-miss download: attach filename and stream full file bytes
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(download.metadata().getFilename())
                .build());

        return ResponseEntity.ok()
                .headers(headers)
                .cacheControl(cacheControl)
                .eTag(eTag)
                .contentType(MediaType.parseMediaType(download.metadata().getActualMimeType()))
                .contentLength(download.metadata().getFileSizeBytes())
                .body(download.resource());
    }

    /**
     * Shared helper constructing the streaming HTTP download response with safe
     * attachment headers.
     *
     * @param download the {@link FileDownload} containing metadata and streamable
     *                 resource
     * @return configured {@link ResponseEntity} ready for streaming
     */
    private ResponseEntity<Resource> buildDownloadResponse(FileDownload download) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(download.metadata().getFilename())
                .build());

        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.parseMediaType(download.metadata().getActualMimeType()))
                .contentLength(download.metadata().getFileSizeBytes())
                .body(download.resource());
    }

    /**
     * Constructs a hardened inline preview response with anti-sniffing and no-store
     * headers, upgrading {@code audio/*} and {@code video/*} Range requests to
     * HTTP {@code 206 Partial Content}.
     *
     * @param preview        verified metadata and streamable {@link Resource}
     * @param requestHeaders incoming HTTP headers containing optional {@code Range}
     * @return configured inline {@link ResponseEntity}
     */
    private ResponseEntity<?> buildPreviewResponse(FileDownload preview, HttpHeaders requestHeaders) {
        String actualMime = preview.metadata().getActualMimeType();
        MediaType mediaType = MediaType.parseMediaType(actualMime);
        long contentLength = preview.metadata().getFileSizeBytes();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(preview.metadata().getFilename())
                .build());
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setCacheControl("no-store");
        headers.set("Accept-Ranges", "bytes");

        boolean isStreamableMedia = actualMime.startsWith("video/") || actualMime.startsWith("audio/");
        List<HttpRange> ranges = requestHeaders.getRange();

        if (isStreamableMedia && !ranges.isEmpty()) {
            HttpRange range = ranges.get(0);
            long start = range.getRangeStart(contentLength);
            long end = range.getRangeEnd(contentLength);
            long rangeLength = Math.min(PREVIEW_CHUNK_SIZE_BYTES, end - start + 1);
            ResourceRegion region = new ResourceRegion(preview.resource(), start, rangeLength);

            return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                    .headers(headers)
                    .contentType(mediaType)
                    .body(region);
        }

        return ResponseEntity.ok()
                .headers(headers)
                .contentType(mediaType)
                .contentLength(contentLength)
                .body(preview.resource());
    }

}