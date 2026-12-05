package com.cloudbucket.backend.storage.dto;

import java.util.List;

public record FolderContentsResponse(
        FolderSummaryResponse folder,
        List<BreadcrumbItem> breadcrumbs,
        List<FolderSummaryResponse> folders,
        List<FileResponse> files
) {
}
