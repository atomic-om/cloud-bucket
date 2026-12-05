package com.cloudbucket.backend.storage.dto;

import org.springframework.core.io.Resource;

public record DownloadedFile(
        String originalName,
        String contentType,
        long sizeBytes,
        Resource resource
) {
}
