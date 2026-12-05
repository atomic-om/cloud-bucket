package com.cloudbucket.backend.storage.dto;

import java.util.UUID;

public record UpdateFolderRequest(
        String name,
        UUID parentId,
        Boolean moveToRoot
) {
    public UpdateFolderRequest {
        name = name != null ? name.trim() : null;
    }
}
