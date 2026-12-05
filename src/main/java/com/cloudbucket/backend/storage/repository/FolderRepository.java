package com.cloudbucket.backend.storage.repository;

import com.cloudbucket.backend.storage.entity.Folder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FolderRepository extends JpaRepository<Folder, UUID> {

    Optional<Folder> findByIdAndOwnerId(UUID id, UUID ownerId);

    List<Folder> findAllByOwnerIdAndParentIsNullOrderByNameAsc(UUID ownerId);

    List<Folder> findAllByOwnerIdAndParentIdOrderByNameAsc(UUID ownerId, UUID parentId);

    List<Folder> findAllByOwnerIdAndNameContainingIgnoreCaseOrderByNameAsc(UUID ownerId, String query);

    @Query("""
            SELECT f FROM Folder f
            WHERE f.owner.id = :ownerId
              AND LOWER(f.name) LIKE LOWER(CONCAT('%', :escapedQuery, '%')) ESCAPE '\\'
            ORDER BY f.name ASC
            """)
    List<Folder> searchByOwnerIdAndEscapedName(
            @Param("ownerId") UUID ownerId,
            @Param("escapedQuery") String escapedQuery
    );

    long countByOwnerId(UUID ownerId);

    boolean existsByOwnerIdAndParentIsNullAndNameIgnoreCase(UUID ownerId, String name);

    boolean existsByOwnerIdAndParentIdAndNameIgnoreCase(UUID ownerId, UUID parentId, String name);

    boolean existsByOwnerIdAndParentIsNullAndNameIgnoreCaseAndIdNot(UUID ownerId, String name, UUID id);

    boolean existsByOwnerIdAndParentIdAndNameIgnoreCaseAndIdNot(UUID ownerId, UUID parentId, String name, UUID id);
}
