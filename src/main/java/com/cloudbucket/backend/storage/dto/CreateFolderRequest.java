package com.cloudbucket.backend.storage.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateFolderRequest(
        @NotBlank(message = "Folder name is required")
        @Size(min = 1, max = 255, message = "Folder name must be between 1 and 255 characters")
        String name,
        UUID parentId
) {
    public CreateFolderRequest {
        name = name != null ? name.trim() : null;
    }
}
