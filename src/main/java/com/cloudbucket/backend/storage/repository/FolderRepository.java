package com.cloudbucket.backend.storage.repository;

import com.cloudbucket.backend.storage.entity.Folder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FolderRepository extends JpaRepository<Folder, UUID> {

    Optional<Folder> findByIdAndOwnerId(UUID id, UUID ownerId);

    List<Folder> findAllByOwnerIdAndParentIsNullOrderByNameAsc(UUID ownerId);

    List<Folder> findAllByOwnerIdAndParentIdOrderByNameAsc(UUID ownerId, UUID parentId);

    boolean existsByOwnerIdAndParentIsNullAndNameIgnoreCase(UUID ownerId, String name);

    boolean existsByOwnerIdAndParentIdAndNameIgnoreCase(UUID ownerId, UUID parentId, String name);

    boolean existsByOwnerIdAndParentIsNullAndNameIgnoreCaseAndIdNot(UUID ownerId, String name, UUID id);

    boolean existsByOwnerIdAndParentIdAndNameIgnoreCaseAndIdNot(UUID ownerId, UUID parentId, String name, UUID id);
}
