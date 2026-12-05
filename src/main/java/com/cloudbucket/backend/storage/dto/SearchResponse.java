package com.cloudbucket.backend.storage.dto;

import com.cloudbucket.backend.common.dto.PageResponse;

import java.util.List;

public record SearchResponse(
        String query,
        List<FolderSummaryResponse> folders,
        PageResponse<FileResponse> files
) {
}
