package com.cloudbucket.backend.auth.repository;

import com.cloudbucket.backend.auth.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE User u SET u.storageUsed = u.storageUsed + :bytes WHERE u.id = :userId AND u.storageUsed + :bytes <= u.storageQuota")
    int reserveStorage(@Param("userId") UUID userId, @Param("bytes") long bytes);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE User u SET u.storageUsed = CASE WHEN u.storageUsed >= :bytes THEN u.storageUsed - :bytes ELSE 0 END WHERE u.id = :userId")
    int releaseStorage(@Param("userId") UUID userId, @Param("bytes") long bytes);
}
