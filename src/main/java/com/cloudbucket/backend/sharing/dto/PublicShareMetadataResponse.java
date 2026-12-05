package com.cloudbucket.backend.sharing.dto;

import com.cloudbucket.backend.sharing.entity.ShareLink;
import com.cloudbucket.backend.storage.entity.StoredFile;

import java.time.Instant;

public record PublicShareMetadataResponse(
        String token,
        String fileName,
        String contentType,
        long sizeBytes,
        boolean passwordProtected,
        Instant expiresAt
) {
    public static PublicShareMetadataResponse from(ShareLink shareLink) {
        StoredFile file = shareLink.getFile();
        return new PublicShareMetadataResponse(
                shareLink.getToken(),
                file.getOriginalName(),
                file.getContentType(),
                file.getSizeBytes(),
                shareLink.getPasswordHash() != null,
                shareLink.getExpiresAt()
        );
    }
}
