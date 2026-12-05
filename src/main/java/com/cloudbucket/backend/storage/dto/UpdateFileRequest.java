package com.cloudbucket.backend.storage.dto;

import java.util.UUID;

public record UpdateFileRequest(
        String name,
        UUID folderId,
        Boolean moveToRoot
) {
    public UpdateFileRequest {
        name = name != null ? name.trim() : null;
    }
}
