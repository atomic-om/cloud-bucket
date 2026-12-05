package com.cloudbucket.backend.storage.repository;

import com.cloudbucket.backend.storage.entity.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StoredFileRepository extends JpaRepository<StoredFile, UUID> {

    Optional<StoredFile> findByIdAndOwnerId(UUID id, UUID ownerId);

    List<StoredFile> findAllByOwnerIdAndFolderIsNullOrderByOriginalNameAsc(UUID ownerId);

    List<StoredFile> findAllByOwnerIdAndFolderIdOrderByOriginalNameAsc(UUID ownerId, UUID folderId);

    List<StoredFile> findAllByOwnerIdAndFolderIdIn(UUID ownerId, Collection<UUID> folderIds);

    boolean existsByOwnerIdAndFolderIsNullAndOriginalNameIgnoreCase(UUID ownerId, String originalName);

    boolean existsByOwnerIdAndFolderIdAndOriginalNameIgnoreCase(UUID ownerId, UUID folderId, String originalName);

    boolean existsByOwnerIdAndFolderIsNullAndOriginalNameIgnoreCaseAndIdNot(UUID ownerId, String originalName, UUID id);

    boolean existsByOwnerIdAndFolderIdAndOriginalNameIgnoreCaseAndIdNot(
            UUID ownerId,
            UUID folderId,
            String originalName,
            UUID id
    );
}
