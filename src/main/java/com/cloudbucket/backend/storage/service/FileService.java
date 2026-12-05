package com.cloudbucket.backend.storage.service;

import com.cloudbucket.backend.auth.repository.UserRepository;
import com.cloudbucket.backend.common.dto.PageResponse;
import com.cloudbucket.backend.common.exception.BadRequestException;
import com.cloudbucket.backend.common.exception.DuplicateResourceException;
import com.cloudbucket.backend.common.exception.ResourceNotFoundException;
import com.cloudbucket.backend.common.exception.StorageException;
import com.cloudbucket.backend.common.exception.StorageQuotaExceededException;
import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.sharing.repository.ShareLinkRepository;
import com.cloudbucket.backend.storage.dto.DownloadedFile;
import com.cloudbucket.backend.storage.dto.FileResponse;
import com.cloudbucket.backend.storage.dto.UpdateFileRequest;
import com.cloudbucket.backend.storage.entity.Folder;
import com.cloudbucket.backend.storage.entity.StoredFile;
import com.cloudbucket.backend.storage.provider.StorageProvider;
import com.cloudbucket.backend.storage.provider.StoredObjectResult;
import com.cloudbucket.backend.storage.repository.FolderRepository;
import com.cloudbucket.backend.storage.repository.StoredFileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "originalName", "sizeBytes", "createdAt", "updatedAt"
    );

    private final StoredFileRepository storedFileRepository;
    private final FolderRepository folderRepository;
    private final ShareLinkRepository shareLinkRepository;
    private final UserRepository userRepository;
    private final StorageProvider storageProvider;

    @Transactional
    public FileResponse uploadFile(UserPrincipal principal, MultipartFile file, UUID folderId) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("File must not be empty");
        }

        String sanitizedName = StorageNameUtils.sanitizeFilename(file.getOriginalFilename());
        if (folderId != null && folderRepository.findByIdAndOwnerId(folderId, ownerId).isEmpty()) {
            throw new ResourceNotFoundException("Folder not found");
        }

        ensureUniqueSiblingFileName(ownerId, folderId, sanitizedName, null);

        long sizeBytes = file.getSize();
        int updatedRows = userRepository.reserveStorage(ownerId, sizeBytes);
        if (updatedRows == 0) {
            throw new StorageQuotaExceededException("Storage quota exceeded");
        }

        String storageKey = ownerId + "/" + UUID.randomUUID();
        String contentType = StorageNameUtils.normalizeContentType(file.getContentType());

        StoredObjectResult storedObject;
        try (InputStream inputStream = file.getInputStream()) {
            storedObject = storageProvider.store(inputStream, storageKey);
        } catch (IOException ex) {
            throw new StorageException("Failed to read uploaded file stream", ex);
        }

        boolean syncActive = TransactionSynchronizationManager.isSynchronizationActive();
        StorageCleanupUtils.deleteOnRollback(storageProvider, storageKey, log);

        try {
            Folder targetFolder = folderId != null ? folderRepository.getReferenceById(folderId) : null;
            StoredFile storedFile = StoredFile.builder()
                    .originalName(sanitizedName)
                    .storageKey(storageKey)
                    .contentType(contentType)
                    .sizeBytes(sizeBytes)
                    .checksumSha256(storedObject.checksumSha256())
                    .owner(userRepository.getReferenceById(ownerId))
                    .folder(targetFolder)
                    .build();

            StoredFile saved = storedFileRepository.saveAndFlush(storedFile);
            return FileResponse.from(saved);
        } catch (RuntimeException ex) {
            if (!syncActive) {
                StorageCleanupUtils.deleteBestEffort(storageProvider, storageKey, log);
            }
            if (ex instanceof DataIntegrityViolationException) {
                throw new DuplicateResourceException("A file with this name already exists in this location");
            }
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<FileResponse> listFiles(
            UserPrincipal principal,
            UUID folderId,
            int page,
            int size,
            String sortBy,
            String direction
    ) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);

        if (sortBy == null || !ALLOWED_SORT_FIELDS.contains(sortBy)) {
            throw new BadRequestException("Invalid sortBy field: " + sortBy);
        }

        Sort.Direction sortDirection;
        if ("asc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.ASC;
        } else if ("desc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.DESC;
        } else {
            throw new BadRequestException("Invalid sort direction: " + direction);
        }

        if (folderId != null && folderRepository.findByIdAndOwnerId(folderId, ownerId).isEmpty()) {
            throw new ResourceNotFoundException("Folder not found");
        }

        Pageable pageable = StorageNameUtils.createPageable(page, size, Sort.by(sortDirection, sortBy));
        Page<StoredFile> filesPage = folderId == null
                ? storedFileRepository.findAllByOwnerIdAndFolderIsNull(ownerId, pageable)
                : storedFileRepository.findAllByOwnerIdAndFolderId(ownerId, folderId, pageable);

        return PageResponse.from(filesPage.map(FileResponse::from));
    }

    @Transactional(readOnly = true)
    public DownloadedFile downloadFile(UserPrincipal principal, UUID fileId) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);
        StoredFile storedFile = findOwnedFile(fileId, ownerId);
        Resource resource = storageProvider.loadAsResource(storedFile.getStorageKey());
        return new DownloadedFile(
                storedFile.getOriginalName(),
                storedFile.getContentType(),
                storedFile.getSizeBytes(),
                resource
        );
    }

    @Transactional
    public FileResponse updateFile(UserPrincipal principal, UUID fileId, UpdateFileRequest request) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);
        boolean moveToRoot = Boolean.TRUE.equals(request.moveToRoot());
        if (request.folderId() != null && moveToRoot) {
            throw new BadRequestException("Cannot specify both folderId and moveToRoot");
        }
        if (request.name() == null && request.folderId() == null && !moveToRoot) {
            throw new BadRequestException("At least one field (name, folderId, or moveToRoot) must be provided");
        }

        StoredFile storedFile = findOwnedFile(fileId, ownerId);

        String targetName = request.name() != null
                ? StorageNameUtils.validateItemName(request.name(), "File")
                : storedFile.getOriginalName();

        Folder targetFolder;
        if (moveToRoot) {
            targetFolder = null;
        } else if (request.folderId() != null) {
            targetFolder = folderRepository.findByIdAndOwnerId(request.folderId(), ownerId)
                    .orElseThrow(() -> new ResourceNotFoundException("Target folder not found"));
        } else {
            targetFolder = storedFile.getFolder();
        }

        UUID targetFolderId = targetFolder != null ? targetFolder.getId() : null;
        ensureUniqueSiblingFileName(ownerId, targetFolderId, targetName, storedFile.getId());

        storedFile.setOriginalName(targetName);
        storedFile.setFolder(targetFolder);

        try {
            StoredFile updated = storedFileRepository.saveAndFlush(storedFile);
            return FileResponse.from(updated);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException("A file with this name already exists in this location");
        }
    }

    @Transactional
    public void deleteFile(UserPrincipal principal, UUID fileId) {
        UUID ownerId = StorageNameUtils.requireUserId(principal);
        StoredFile storedFile = findOwnedFile(fileId, ownerId);

        String storageKey = storedFile.getStorageKey();
        long sizeBytes = storedFile.getSizeBytes();

        shareLinkRepository.deleteAllByFileId(storedFile.getId());
        shareLinkRepository.flush();

        storedFileRepository.delete(storedFile);
        storedFileRepository.flush();

        if (sizeBytes > 0) {
            userRepository.releaseStorage(ownerId, sizeBytes);
        }
        StorageCleanupUtils.deleteAfterCommit(storageProvider, List.of(storageKey), log);
    }

    private StoredFile findOwnedFile(UUID fileId, UUID ownerId) {
        return storedFileRepository.findByIdAndOwnerId(fileId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("File not found"));
    }

    private void ensureUniqueSiblingFileName(UUID ownerId, UUID folderId, String originalName, UUID excludeFileId) {
        boolean exists;
        if (excludeFileId == null) {
            exists = folderId == null
                    ? storedFileRepository.existsByOwnerIdAndFolderIsNullAndOriginalNameIgnoreCase(
                    ownerId, originalName)
                    : storedFileRepository.existsByOwnerIdAndFolderIdAndOriginalNameIgnoreCase(
                    ownerId, folderId, originalName);
        } else {
            exists = folderId == null
                    ? storedFileRepository.existsByOwnerIdAndFolderIsNullAndOriginalNameIgnoreCaseAndIdNot(
                    ownerId, originalName, excludeFileId)
                    : storedFileRepository.existsByOwnerIdAndFolderIdAndOriginalNameIgnoreCaseAndIdNot(
                    ownerId, folderId, originalName, excludeFileId);
        }
        if (exists) {
            throw new DuplicateResourceException("A file with this name already exists in this location");
        }
    }
}
