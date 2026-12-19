package com.filevault.modules.file.controller;

import com.filevault.common.dto.ApiResponse;
import com.filevault.modules.file.dto.CreateFolderRequest;
import com.filevault.modules.file.dto.FileResponse;
import com.filevault.modules.file.dto.FileSearchCriteria;
import com.filevault.modules.file.dto.UploadResponse;
import com.filevault.modules.file.service.FileService;
import com.filevault.modules.file.service.FileService.FileDownload;
import com.filevault.modules.file.service.FileService.FolderSummary;
import com.filevault.modules.user.dto.StorageStatsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.List;
import java.util.UUID;

/**
 * REST controller exposing protected endpoints for core Secure File Vault
 * operations.
 *
 * <p>
 * Provides HTTP endpoints under {@code /api/v1/files} for:
 * <ul>
 * <li>Multipart file uploads with CAS deduplication and magic-byte
 * inspection.</li>
 * <li>Streaming file downloads with verified MIME types and download
 * tracking.</li>
 * <li>Directory listing, dynamic multi-criteria search, and reference-counted
 * deletion.</li>
 * <li>Virtual folder creation/listing and user CAS storage statistics.</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
@Tag(name = "File Vault", description = "Endpoints for uploading, downloading, searching, and organizing files")
@SecurityRequirement(name = "BearerAuth")
public class FileController {

    /**
     * Core vault service handling CAS deduplication, quota checks, and file
     * operations.
     */
    private final FileService fileService;

    /**
     * Uploads a file to the authenticated user's vault, optionally inside a target
     * folder.
     *
     * @param file           the binary multipart file payload
     * @param folderId       optional parent folder UUID (places file at root when
     *                       omitted)
     * @param authentication active Spring Security principal from the JWT token
     * @return HTTP 201 Created wrapping {@link UploadResponse} with deduplication
     *         metrics
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a file", description = "Uploads a file with optional Idempotency-Key retry protection, magic-byte MIME verification, quota check, and SHA-256 CAS deduplication.")
    public ResponseEntity<ApiResponse<UploadResponse>> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "folderId", required = false) UUID folderId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            Authentication authentication) {
        log.info("HTTP POST /api/v1/files/upload by user '{}' (filename='{}', idempotencyKey ={})",
                authentication.getName(), file.getOriginalFilename(), idempotencyKey);
        UploadResponse response = fileService.uploadFile(authentication.getName(), file, folderId, idempotencyKey);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "File uploaded successfully"));
    }

    /**
     * Streams a stored file's binary content for download using its verified MIME
     * type.
     *
     * @param id             UUID of the logical user file
     * @param authentication active Spring Security principal
     * @return HTTP 200 OK streaming the raw {@link Resource} bytes with attachment
     *         headers
     */
    @GetMapping("/{id}/download")
    @Operation(summary = "Download a file", description = "Streams the file bytes from CAS storage and increments the download counter.")
    public ResponseEntity<Resource> downloadFile(
            @PathVariable UUID id,
            Authentication authentication) {
        log.info("HTTP GET /api/v1/files/{}/download by user '{}'", id, authentication.getName());
        FileDownload download = fileService.downloadFile(authentication.getName(), id);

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
     * Retrieves sanitized metadata for a single file owned by the authenticated
     * user.
     *
     * @param id             UUID of the target file
     * @param authentication active Spring Security principal
     * @return HTTP 200 OK wrapping {@link FileResponse}
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get file metadata", description = "Returns sanitized metadata for a single owned file.")
    public ResponseEntity<ApiResponse<FileResponse>> getFileMetadata(
            @PathVariable UUID id,
            Authentication authentication) {
        FileResponse response = fileService.getFileMetadata(authentication.getName(), id);
        return ResponseEntity.ok(ApiResponse.success(response, "File metadata retrieved successfully"));
    }

    /**
     * Lists files in the user's root directory or inside a specified folder.
     *
     * @param folderId       optional parent folder UUID ({@code null} lists
     *                       root-level files)
     * @param authentication active Spring Security principal
     * @return HTTP 200 OK wrapping a list of {@link FileResponse} items
     */
    @GetMapping
    @Operation(summary = "List files in directory", description = "Lists files in the root vault or inside a specific folder when folderId is supplied.")
    public ResponseEntity<ApiResponse<List<FileResponse>>> listFiles(
            @RequestParam(value = "folderId", required = false) UUID folderId,
            Authentication authentication) {
        List<FileResponse> files = fileService.listFiles(authentication.getName(), folderId);
        return ResponseEntity.ok(ApiResponse.success(files, "Files retrieved successfully"));
    }

    /**
     * Searches and filters the user's files dynamically with pagination and
     * sorting.
     *
     * @param criteria       optional filter query parameters bound into
     *                       {@link FileSearchCriteria}
     * @param pageable       pagination and sorting parameters (defaults to 20
     *                       items, newest first)
     * @param authentication active Spring Security principal
     * @return HTTP 200 OK wrapping a paginated {@link Page} of {@link FileResponse}
     *         results
     */
    @GetMapping("/search")
    @Operation(summary = "Search and filter files", description = "Performs dynamic multi-criteria search across filenames, MIME types, sizes, and dates.")
    public ResponseEntity<ApiResponse<Page<FileResponse>>> searchFiles(
            @Valid @ModelAttribute FileSearchCriteria criteria,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            Authentication authentication) {
        Page<FileResponse> results = fileService.searchFiles(authentication.getName(), criteria, pageable);
        return ResponseEntity.ok(ApiResponse.success(results, "Search completed successfully"));
    }

    /**
     * Deletes a logical file reference, refunds quota, and prunes the disk blob if
     * unreferenced.
     *
     * @param id             UUID of the file to delete
     * @param authentication active Spring Security principal
     * @return HTTP 200 OK confirming deletion
     */
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a file", description = "Deletes the user's file, refunds quota, and deletes the physical CAS blob if reference count reaches 0.")
    public ResponseEntity<ApiResponse<Void>> deleteFile(
            @PathVariable UUID id,
            Authentication authentication) {
        log.info("HTTP DELETE /api/v1/files/{} by user '{}'", id, authentication.getName());
        fileService.deleteFile(authentication.getName(), id);
        return ResponseEntity.ok(ApiResponse.success(null, "File deleted successfully"));
    }

    /**
     * Creates a new virtual folder in the user's vault.
     *
     * @param request        validated folder creation payload
     * @param authentication active Spring Security principal
     * @return HTTP 201 Created wrapping the created {@link FolderSummary}
     */
    @PostMapping("/folders")
    @Operation(summary = "Create a folder", description = "Creates a new virtual folder at root or inside a parent folder.")
    public ResponseEntity<ApiResponse<FolderSummary>> createFolder(
            @Valid @RequestBody CreateFolderRequest request,
            Authentication authentication) {
        FolderSummary folder = fileService.createFolder(authentication.getName(), request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(folder, "Folder created successfully"));
    }

    /**
     * Lists virtual folders at root level or inside a specific parent folder.
     *
     * @param parentId       optional parent folder UUID ({@code null} lists root
     *                       folders)
     * @param authentication active Spring Security principal
     * @return HTTP 200 OK wrapping alphabetically sorted {@link FolderSummary}
     *         items
     */
    @GetMapping("/folders")
    @Operation(summary = "List folders", description = "Lists folders alphabetically at root or under a parent folder.")
    public ResponseEntity<ApiResponse<List<FolderSummary>>> listFolders(
            @RequestParam(value = "parentId", required = false) UUID parentId,
            Authentication authentication) {
        List<FolderSummary> folders = fileService.listFolders(authentication.getName(), parentId);
        return ResponseEntity.ok(ApiResponse.success(folders, "Folders retrieved successfully"));
    }

    /**
     * Retrieves Content-Addressable Storage deduplication and space-savings
     * statistics.
     *
     * @param authentication active Spring Security principal
     * @return HTTP 200 OK wrapping {@link StorageStatsResponse}
     */
    @GetMapping("/stats")
    @Operation(summary = "Get storage & deduplication stats", description = "Returns logical vs. physical byte metrics, saved bytes, and deduplication efficiency ratio.")
    public ResponseEntity<ApiResponse<StorageStatsResponse>> getStorageStats(Authentication authentication) {
        StorageStatsResponse stats = fileService.getStorageStats(authentication.getName());
        return ResponseEntity.ok(ApiResponse.success(stats, "Storage statistics retrieved successfully"));
    }
}