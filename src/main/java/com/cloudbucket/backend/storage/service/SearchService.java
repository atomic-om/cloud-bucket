package com.cloudbucket.backend.storage.service;

import com.cloudbucket.backend.common.dto.PageResponse;
import com.cloudbucket.backend.common.exception.BadRequestException;
import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.storage.dto.FileResponse;
import com.cloudbucket.backend.storage.dto.FolderSummaryResponse;
import com.cloudbucket.backend.storage.dto.SearchResponse;
import com.cloudbucket.backend.storage.entity.StoredFile;
import com.cloudbucket.backend.storage.repository.FolderRepository;
import com.cloudbucket.backend.storage.repository.StoredFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SearchService {

    private final FolderRepository folderRepository;
    private final StoredFileRepository storedFileRepository;

    @Transactional(readOnly = true)
    public SearchResponse search(UserPrincipal principal, String query, String type, int page, int size) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);

        String trimmedQuery = query != null ? query.trim() : "";
        if (trimmedQuery.isEmpty()) {
            throw new BadRequestException("Search query must not be blank");
        }

        String normalizedType = type != null ? type.trim().toLowerCase(Locale.ROOT) : "all";
        Pageable pageable = StorageNameUtils.createPageable(
                page, size, Sort.by(Sort.Direction.ASC, "originalName")
        );
        String escapedQuery = StorageNameUtils.escapeLikeWildcards(trimmedQuery);

        List<FolderSummaryResponse> folders = switch (normalizedType) {
            case "all", "folders" -> folderRepository.searchByOwnerIdAndEscapedName(ownerId, escapedQuery)
                    .stream()
                    .map(FolderSummaryResponse::from)
                    .toList();
            case "images", "documents", "videos", "audio" -> List.of();
            default -> throw new BadRequestException("Invalid search type: " + type);
        };

        Page<StoredFile> filesPage = switch (normalizedType) {
            case "all" -> storedFileRepository.searchByOwnerIdAndEscapedName(ownerId, escapedQuery, pageable);
            case "folders" -> Page.empty(pageable);
            case "images" -> storedFileRepository.searchByOwnerIdAndEscapedNameAndContentTypePrefix(
                    ownerId, escapedQuery, "image/", pageable);
            case "videos" -> storedFileRepository.searchByOwnerIdAndEscapedNameAndContentTypePrefix(
                    ownerId, escapedQuery, "video/", pageable);
            case "audio" -> storedFileRepository.searchByOwnerIdAndEscapedNameAndContentTypePrefix(
                    ownerId, escapedQuery, "audio/", pageable);
            case "documents" -> storedFileRepository.searchDocumentsByOwnerIdAndEscapedName(
                    ownerId, escapedQuery, pageable);
            default -> throw new BadRequestException("Invalid search type: " + type);
        };

        return new SearchResponse(
                trimmedQuery,
                folders,
                PageResponse.from(filesPage.map(FileResponse::from))
        );
    }
}
