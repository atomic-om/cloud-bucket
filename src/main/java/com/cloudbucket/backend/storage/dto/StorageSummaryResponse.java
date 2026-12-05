package com.cloudbucket.backend.storage.dto;

import java.util.List;

public record StorageSummaryResponse(
        long storageQuota,
        long storageUsed,
        long storageRemaining,
        double usagePercentage,
        long totalFiles,
        long totalFolders,
        List<CategoryStorageBreakdown> categories
) {
}
