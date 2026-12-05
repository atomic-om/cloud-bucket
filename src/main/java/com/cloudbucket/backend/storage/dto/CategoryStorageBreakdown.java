package com.cloudbucket.backend.storage.dto;

public record CategoryStorageBreakdown(
        String category,
        long fileCount,
        long totalBytes
) {
}
