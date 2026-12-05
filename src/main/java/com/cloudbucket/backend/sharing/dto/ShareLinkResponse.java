package com.cloudbucket.backend.sharing.dto;

import com.cloudbucket.backend.sharing.entity.ShareLink;
import com.cloudbucket.backend.storage.entity.StoredFile;

import java.time.Instant;
import java.util.UUID;

public record ShareLinkResponse(
        UUID id,
        String token,
        String shareUrl,
        UUID fileId,
        String fileName,
        long sizeBytes,
        boolean passwordProtected,
        Instant expiresAt,
        long downloadCount,
        Instant createdAt
) {
    public static ShareLinkResponse from(ShareLink shareLink) {
        StoredFile file = shareLink.getFile();
        return new ShareLinkResponse(
                shareLink.getId(),
                shareLink.getToken(),
                "/api/v1/public/shares/" + shareLink.getToken(),
                file.getId(),
                file.getOriginalName(),
                file.getSizeBytes(),
                shareLink.getPasswordHash() != null,
                shareLink.getExpiresAt(),
                shareLink.getDownloadCount(),
                shareLink.getCreatedAt()
        );
    }
}
