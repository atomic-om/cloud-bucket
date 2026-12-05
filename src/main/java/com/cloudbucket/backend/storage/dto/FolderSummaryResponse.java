package com.cloudbucket.backend.storage.dto;

import com.cloudbucket.backend.storage.entity.Folder;

import java.time.Instant;
import java.util.UUID;

public record FolderSummaryResponse(
        UUID id,
        String name,
        UUID parentId,
        Instant createdAt,
        Instant updatedAt
) {
    public static FolderSummaryResponse from(Folder folder) {
        return new FolderSummaryResponse(
                folder.getId(),
                folder.getName(),
                folder.getParent() != null ? folder.getParent().getId() : null,
                folder.getCreatedAt(),
                folder.getUpdatedAt()
        );
    }
}
