package com.cloudbucket.backend.storage.provider;

public record StoredObjectResult(
        String storageKey,
        long sizeBytes,
        String checksumSha256
) {
}
