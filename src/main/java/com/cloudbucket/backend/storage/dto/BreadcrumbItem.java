package com.cloudbucket.backend.storage.dto;

import java.util.UUID;

public record BreadcrumbItem(
        UUID id,
        String name
) {
}
