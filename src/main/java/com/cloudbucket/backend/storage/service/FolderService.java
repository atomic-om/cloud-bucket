package com.cloudbucket.backend.storage.service;

import com.cloudbucket.backend.auth.repository.UserRepository;
import com.cloudbucket.backend.common.exception.BadRequestException;
import com.cloudbucket.backend.common.exception.DuplicateResourceException;
import com.cloudbucket.backend.common.exception.ResourceNotFoundException;
import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.sharing.repository.ShareLinkRepository;
import com.cloudbucket.backend.storage.dto.BreadcrumbItem;
import com.cloudbucket.backend.storage.dto.CreateFolderRequest;
import com.cloudbucket.backend.storage.dto.FileResponse;
import com.cloudbucket.backend.storage.dto.FolderContentsResponse;
import com.cloudbucket.backend.storage.dto.FolderSummaryResponse;
import com.cloudbucket.backend.storage.dto.UpdateFolderRequest;
import com.cloudbucket.backend.storage.entity.Folder;
import com.cloudbucket.backend.storage.entity.StoredFile;
import com.cloudbucket.backend.storage.provider.StorageProvider;
import com.cloudbucket.backend.storage.repository.FolderRepository;
import com.cloudbucket.backend.storage.repository.StoredFileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FolderService {

    private final FolderRepository folderRepository;
    private final StoredFileRepository storedFileRepository;
    private final ShareLinkRepository shareLinkRepository;
    private final UserRepository userRepository;
    private final StorageProvider storageProvider;

    @Transactional
    public FolderSummaryResponse createFolder(UserPrincipal principal, CreateFolderRequest request) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);
        String validatedName = StorageNameUtils.validateItemName(request.name(), "Folder");

        Folder parent = request.parentId() != null
                ? findOwnedFolder(request.parentId(), ownerId, "Parent folder not found")
                : null;
        UUID parentId = parent != null ? parent.getId() : null;

        ensureUniqueSiblingFolderName(ownerId, parentId, validatedName, null);

        Folder folder = Folder.builder()
                .name(validatedName)
                .owner(userRepository.getReferenceById(ownerId))
                .parent(parent)
                .build();

        try {
            Folder saved = folderRepository.saveAndFlush(folder);
            return FolderSummaryResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException("A folder with this name already exists in this location");
        }
    }

    @Transactional(readOnly = true)
    public FolderContentsResponse getRootContents(UserPrincipal principal) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);

        List<FolderSummaryResponse> childFolders = folderRepository
                .findAllByOwnerIdAndParentIsNullOrderByNameAsc(ownerId)
                .stream()
                .map(FolderSummaryResponse::from)
                .toList();

        List<FileResponse> files = storedFileRepository
                .findAllByOwnerIdAndFolderIsNullOrderByOriginalNameAsc(ownerId)
                .stream()
                .map(FileResponse::from)
                .toList();

        return new FolderContentsResponse(null, List.of(), childFolders, files);
    }

    @Transactional(readOnly = true)
    public FolderContentsResponse getFolderContents(UserPrincipal principal, UUID folderId) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);
        Folder folder = findOwnedFolder(folderId, ownerId, "Folder not found");

        List<BreadcrumbItem> breadcrumbs = buildBreadcrumbs(folder);

        List<FolderSummaryResponse> childFolders = folderRepository
                .findAllByOwnerIdAndParentIdOrderByNameAsc(ownerId, folderId)
                .stream()
                .map(FolderSummaryResponse::from)
                .toList();

        List<FileResponse> files = storedFileRepository
                .findAllByOwnerIdAndFolderIdOrderByOriginalNameAsc(ownerId, folderId)
                .stream()
                .map(FileResponse::from)
                .toList();

        return new FolderContentsResponse(FolderSummaryResponse.from(folder), breadcrumbs, childFolders, files);
    }

    @Transactional
    public FolderSummaryResponse updateFolder(UserPrincipal principal, UUID folderId, UpdateFolderRequest request) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);
        boolean moveToRoot = Boolean.TRUE.equals(request.moveToRoot());
        if (request.parentId() != null && moveToRoot) {
            throw new BadRequestException("Cannot specify both parentId and moveToRoot");
        }
        if (request.name() == null && request.parentId() == null && !moveToRoot) {
            throw new BadRequestException("At least one field (name, parentId, or moveToRoot) must be provided");
        }

        Folder folder = findOwnedFolder(folderId, ownerId, "Folder not found");

        String targetName = request.name() != null
                ? StorageNameUtils.validateItemName(request.name(), "Folder")
                : folder.getName();

        Folder targetParent = resolveTargetParent(ownerId, folder, request.parentId(), moveToRoot);
        UUID targetParentId = targetParent != null ? targetParent.getId() : null;

        ensureUniqueSiblingFolderName(ownerId, targetParentId, targetName, folder.getId());

        folder.setName(targetName);
        folder.setParent(targetParent);

        try {
            Folder updated = folderRepository.saveAndFlush(folder);
            return FolderSummaryResponse.from(updated);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException("A folder with this name already exists in this location");
        }
    }

    @Transactional
    public void deleteFolder(UserPrincipal principal, UUID folderId) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);
        Folder rootFolder = findOwnedFolder(folderId, ownerId, "Folder not found");

        List<Folder> foldersInTree = new ArrayList<>();
        foldersInTree.add(rootFolder);
        for (int i = 0; i < foldersInTree.size(); i++) {
            Folder current = foldersInTree.get(i);
            foldersInTree.addAll(
                    folderRepository.findAllByOwnerIdAndParentIdOrderByNameAsc(ownerId, current.getId())
            );
        }

        List<UUID> folderIds = foldersInTree.stream().map(Folder::getId).toList();
        List<StoredFile> files = storedFileRepository.findAllByOwnerIdAndFolderIdIn(ownerId, folderIds);

        long totalReclaimedBytes = files.stream().mapToLong(StoredFile::getSizeBytes).sum();
        List<String> storageKeys = files.stream().map(StoredFile::getStorageKey).toList();

        if (!files.isEmpty()) {
            List<UUID> fileIds = files.stream().map(StoredFile::getId).toList();
            shareLinkRepository.deleteAllByFileIdIn(fileIds);
            shareLinkRepository.flush();

            storedFileRepository.deleteAll(files);
            storedFileRepository.flush();
        }

        for (int i = foldersInTree.size() - 1; i >= 0; i--) {
            folderRepository.delete(foldersInTree.get(i));
        }
        folderRepository.flush();

        if (totalReclaimedBytes > 0) {
            userRepository.releaseStorage(ownerId, totalReclaimedBytes);
        }

        StorageCleanupUtils.deleteAfterCommit(storageProvider, storageKeys, log);
    }

    private Folder findOwnedFolder(UUID folderId, UUID ownerId, String notFoundMessage) {
        return folderRepository.findByIdAndOwnerId(folderId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException(notFoundMessage));
    }

    private Folder resolveTargetParent(UUID ownerId, Folder folder, UUID requestedParentId, boolean moveToRoot) {
        if (moveToRoot) {
            return null;
        }
        if (requestedParentId == null) {
            return folder.getParent();
        }
        Folder candidateParent = findOwnedFolder(requestedParentId, ownerId, "Target parent folder not found");
        ensureNoFolderCycle(folder.getId(), candidateParent);
        return candidateParent;
    }

    private void ensureNoFolderCycle(UUID folderId, Folder candidateParent) {
        Set<UUID> visited = new HashSet<>();
        Folder cursor = candidateParent;
        while (cursor != null) {
            if (cursor.getId().equals(folderId)) {
                throw new BadRequestException("Cannot move a folder into itself or any of its descendants");
            }
            if (!visited.add(cursor.getId())) {
                break;
            }
            cursor = cursor.getParent();
        }
    }

    private void ensureUniqueSiblingFolderName(UUID ownerId, UUID parentId, String name, UUID excludeFolderId) {
        boolean exists;
        if (excludeFolderId == null) {
            exists = parentId == null
                    ? folderRepository.existsByOwnerIdAndParentIsNullAndNameIgnoreCase(ownerId, name)
                    : folderRepository.existsByOwnerIdAndParentIdAndNameIgnoreCase(ownerId, parentId, name);
        } else {
            exists = parentId == null
                    ? folderRepository.existsByOwnerIdAndParentIsNullAndNameIgnoreCaseAndIdNot(
                    ownerId, name, excludeFolderId)
                    : folderRepository.existsByOwnerIdAndParentIdAndNameIgnoreCaseAndIdNot(
                    ownerId, parentId, name, excludeFolderId);
        }
        if (exists) {
            throw new DuplicateResourceException("A folder with this name already exists in this location");
        }
    }

    private List<BreadcrumbItem> buildBreadcrumbs(Folder folder) {
        List<BreadcrumbItem> trail = new ArrayList<>();
        Set<UUID> visited = new HashSet<>();
        Folder cursor = folder;
        while (cursor != null && visited.add(cursor.getId())) {
            trail.add(new BreadcrumbItem(cursor.getId(), cursor.getName()));
            cursor = cursor.getParent();
        }
        Collections.reverse(trail);
        return trail;
    }
}
