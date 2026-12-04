package com.cloudbucket.backend.auth.dto;

import com.cloudbucket.backend.auth.entity.User;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String email,
        String fullName,
        long storageQuota,
        long storageUsed,
        Instant createdAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getStorageQuota(),
                user.getStorageUsed(),
                user.getCreatedAt()
        );
    }
}
