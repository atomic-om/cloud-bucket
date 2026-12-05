package com.cloudbucket.backend.sharing.repository;

import com.cloudbucket.backend.sharing.entity.ShareLink;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShareLinkRepository extends JpaRepository<ShareLink, UUID> {

    @EntityGraph(attributePaths = {"file"})
    Optional<ShareLink> findByToken(String token);

    @EntityGraph(attributePaths = {"file"})
    List<ShareLink> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    Optional<ShareLink> findByIdAndOwnerId(UUID id, UUID ownerId);

    void deleteAllByFileId(UUID fileId);

    void deleteAllByFileIdIn(Collection<UUID> fileIds);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE ShareLink s SET s.downloadCount = s.downloadCount + 1 WHERE s.id = :id")
    int incrementDownloadCount(@Param("id") UUID id);
}
