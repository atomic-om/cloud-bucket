package com.cloudbucket.backend.storage.dto;

import com.cloudbucket.backend.storage.entity.StoredFile;

import java.time.Instant;
import java.util.UUID;

public record FileResponse(
        UUID id,
        String originalName,
        String contentType,
        long sizeBytes,
        String checksumSha256,
        UUID folderId,
        Instant createdAt,
        Instant updatedAt
) {
    public static FileResponse from(StoredFile file) {
        return new FileResponse(
                file.getId(),
                file.getOriginalName(),
                file.getContentType(),
                file.getSizeBytes(),
                file.getChecksumSha256(),
                file.getFolder() != null ? file.getFolder().getId() : null,
                file.getCreatedAt(),
                file.getUpdatedAt()
        );
    }
}
