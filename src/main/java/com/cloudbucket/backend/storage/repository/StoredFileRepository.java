package com.cloudbucket.backend.storage.repository;

import com.cloudbucket.backend.storage.dto.CategoryStorageBreakdown;
import com.cloudbucket.backend.storage.entity.StoredFile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StoredFileRepository extends JpaRepository<StoredFile, UUID> {

    Optional<StoredFile> findByIdAndOwnerId(UUID id, UUID ownerId);

    List<StoredFile> findAllByOwnerIdAndFolderIsNullOrderByOriginalNameAsc(UUID ownerId);

    List<StoredFile> findAllByOwnerIdAndFolderIdOrderByOriginalNameAsc(UUID ownerId, UUID folderId);

    Page<StoredFile> findAllByOwnerIdAndFolderIsNull(UUID ownerId, Pageable pageable);

    Page<StoredFile> findAllByOwnerIdAndFolderId(UUID ownerId, UUID folderId, Pageable pageable);

    Page<StoredFile> findAllByOwnerIdAndOriginalNameContainingIgnoreCase(
            UUID ownerId,
            String query,
            Pageable pageable
    );

    Page<StoredFile> findAllByOwnerIdAndOriginalNameContainingIgnoreCaseAndContentTypeStartingWithIgnoreCase(
            UUID ownerId,
            String query,
            String contentTypePrefix,
            Pageable pageable
    );

    @Query("""
            SELECT f FROM StoredFile f
            WHERE f.owner.id = :ownerId
              AND LOWER(f.originalName) LIKE LOWER(CONCAT('%', :escapedQuery, '%')) ESCAPE '\\'
            """)
    Page<StoredFile> searchByOwnerIdAndEscapedName(
            @Param("ownerId") UUID ownerId,
            @Param("escapedQuery") String escapedQuery,
            Pageable pageable
    );

    @Query("""
            SELECT f FROM StoredFile f
            WHERE f.owner.id = :ownerId
              AND LOWER(f.originalName) LIKE LOWER(CONCAT('%', :escapedQuery, '%')) ESCAPE '\\'
              AND LOWER(f.contentType) LIKE LOWER(CONCAT(:contentTypePrefix, '%'))
            """)
    Page<StoredFile> searchByOwnerIdAndEscapedNameAndContentTypePrefix(
            @Param("ownerId") UUID ownerId,
            @Param("escapedQuery") String escapedQuery,
            @Param("contentTypePrefix") String contentTypePrefix,
            Pageable pageable
    );

    @Query("""
            SELECT f FROM StoredFile f
            WHERE f.owner.id = :ownerId
              AND LOWER(f.originalName) LIKE LOWER(CONCAT('%', :escapedQuery, '%')) ESCAPE '\\'
              AND (
                  LOWER(f.contentType) LIKE 'text/%'
                  OR LOWER(f.contentType) = 'application/pdf'
                  OR LOWER(f.contentType) LIKE 'application/msword%'
                  OR LOWER(f.contentType) LIKE 'application/vnd.openxmlformats-officedocument%'
                  OR LOWER(f.contentType) LIKE 'application/vnd.ms-%'
                  OR LOWER(f.contentType) LIKE 'application/rtf%'
                  OR LOWER(f.contentType) LIKE 'application/vnd.oasis.opendocument%'
              )
            """)
    Page<StoredFile> searchDocumentsByOwnerIdAndEscapedName(
            @Param("ownerId") UUID ownerId,
            @Param("escapedQuery") String escapedQuery,
            Pageable pageable
    );

    long countByOwnerId(UUID ownerId);

    @Query("""
            SELECT new com.cloudbucket.backend.storage.dto.CategoryStorageBreakdown(
                CASE
                    WHEN LOWER(f.contentType) LIKE 'image/%' THEN 'IMAGES'
                    WHEN LOWER(f.contentType) LIKE 'video/%' THEN 'VIDEOS'
                    WHEN LOWER(f.contentType) LIKE 'audio/%' THEN 'AUDIO'
                    WHEN (
                        LOWER(f.contentType) LIKE 'text/%'
                        OR LOWER(f.contentType) = 'application/pdf'
                        OR LOWER(f.contentType) LIKE 'application/msword%'
                        OR LOWER(f.contentType) LIKE 'application/vnd.openxmlformats-officedocument%'
                        OR LOWER(f.contentType) LIKE 'application/vnd.ms-%'
                        OR LOWER(f.contentType) LIKE 'application/rtf%'
                        OR LOWER(f.contentType) LIKE 'application/vnd.oasis.opendocument%'
                    ) THEN 'DOCUMENTS'
                    ELSE 'OTHER'
                END,
                COUNT(f),
                COALESCE(SUM(f.sizeBytes), 0L)
            )
            FROM StoredFile f
            WHERE f.owner.id = :ownerId
            GROUP BY CASE
                WHEN LOWER(f.contentType) LIKE 'image/%' THEN 'IMAGES'
                WHEN LOWER(f.contentType) LIKE 'video/%' THEN 'VIDEOS'
                WHEN LOWER(f.contentType) LIKE 'audio/%' THEN 'AUDIO'
                WHEN (
                    LOWER(f.contentType) LIKE 'text/%'
                    OR LOWER(f.contentType) = 'application/pdf'
                    OR LOWER(f.contentType) LIKE 'application/msword%'
                    OR LOWER(f.contentType) LIKE 'application/vnd.openxmlformats-officedocument%'
                    OR LOWER(f.contentType) LIKE 'application/vnd.ms-%'
                    OR LOWER(f.contentType) LIKE 'application/rtf%'
                    OR LOWER(f.contentType) LIKE 'application/vnd.oasis.opendocument%'
                ) THEN 'DOCUMENTS'
                ELSE 'OTHER'
            END
            """)
    List<CategoryStorageBreakdown> summarizeStorageByCategory(@Param("ownerId") UUID ownerId);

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
