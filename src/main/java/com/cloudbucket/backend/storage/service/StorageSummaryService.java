package com.cloudbucket.backend.storage.service;

import com.cloudbucket.backend.auth.entity.User;
import com.cloudbucket.backend.auth.repository.UserRepository;
import com.cloudbucket.backend.common.exception.ResourceNotFoundException;
import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.storage.dto.CategoryStorageBreakdown;
import com.cloudbucket.backend.storage.dto.StorageSummaryResponse;
import com.cloudbucket.backend.storage.repository.FolderRepository;
import com.cloudbucket.backend.storage.repository.StoredFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StorageSummaryService {

    private static final List<String> ORDERED_CATEGORIES = List.of(
            "IMAGES", "DOCUMENTS", "VIDEOS", "AUDIO", "OTHER"
    );

    private final UserRepository userRepository;
    private final StoredFileRepository storedFileRepository;
    private final FolderRepository folderRepository;

    @Transactional(readOnly = true)
    public StorageSummaryResponse getSummary(UserPrincipal principal) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);
        User user = userRepository.findById(ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        long storageQuota = user.getStorageQuota();
        long storageUsed = user.getStorageUsed();
        long storageRemaining = Math.max(0L, storageQuota - storageUsed);
        double usagePercentage = storageQuota <= 0
                ? 0.0
                : BigDecimal.valueOf(storageUsed)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(storageQuota), 2, RoundingMode.HALF_UP)
                        .doubleValue();

        long totalFiles = storedFileRepository.countByOwnerId(ownerId);
        long totalFolders = folderRepository.countByOwnerId(ownerId);

        Map<String, CategoryStorageBreakdown> breakdownByCategory = storedFileRepository
                .summarizeStorageByCategory(ownerId)
                .stream()
                .collect(Collectors.toMap(CategoryStorageBreakdown::category, Function.identity()));

        List<CategoryStorageBreakdown> categories = ORDERED_CATEGORIES.stream()
                .map(category -> breakdownByCategory.getOrDefault(
                        category, new CategoryStorageBreakdown(category, 0L, 0L)))
                .toList();

        return new StorageSummaryResponse(
                storageQuota,
                storageUsed,
                storageRemaining,
                usagePercentage,
                totalFiles,
                totalFolders,
                categories
        );
    }
}
