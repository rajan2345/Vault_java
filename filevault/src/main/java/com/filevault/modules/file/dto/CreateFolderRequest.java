package com.filevault.modules.file.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Data Transfer Object (DTO) for validating folder creation requests.
 *
 * <p>
 * Enforces safe directory naming rules (no slashes, non-blank, max 255
 * characters)
 * and supports optional nesting under an existing parent folder.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateFolderRequest {

    /**
     * Human-readable name for the new directory.
     * Cannot be blank, exceed 255 characters, or contain path separator characters
     * ({@code /} or {@code \}).
     */
    @NotBlank(message = "Folder name is required")
    @Size(min = 1, max = 255, message = "Folder name must be between 1 and 255 characters")
    @Pattern(regexp = "^[^/\\\\]+$", message = "Folder name cannot contain slashes ('/' or '\\')")
    private String name;

    /**
     * Optional UUID of the enclosing parent folder.
     * When {@code null}, the folder is created at the root level of the user's
     * vault.
     */
    private UUID parentId;
}