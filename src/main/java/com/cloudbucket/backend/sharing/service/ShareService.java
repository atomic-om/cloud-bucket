package com.cloudbucket.backend.sharing.service;

import com.cloudbucket.backend.auth.repository.UserRepository;
import com.cloudbucket.backend.common.exception.InvalidSharePasswordException;
import com.cloudbucket.backend.common.exception.ResourceNotFoundException;
import com.cloudbucket.backend.common.exception.ShareExpiredException;
import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.sharing.dto.CreateShareRequest;
import com.cloudbucket.backend.sharing.dto.PublicShareDownloadRequest;
import com.cloudbucket.backend.sharing.dto.PublicShareMetadataResponse;
import com.cloudbucket.backend.sharing.dto.ShareLinkResponse;
import com.cloudbucket.backend.sharing.entity.ShareLink;
import com.cloudbucket.backend.sharing.repository.ShareLinkRepository;
import com.cloudbucket.backend.storage.dto.DownloadedFile;
import com.cloudbucket.backend.storage.entity.StoredFile;
import com.cloudbucket.backend.storage.provider.StorageProvider;
import com.cloudbucket.backend.storage.repository.StoredFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ShareService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder TOKEN_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final ShareLinkRepository shareLinkRepository;
    private final StoredFileRepository storedFileRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final StorageProvider storageProvider;

    @Transactional
    public ShareLinkResponse createShare(UserPrincipal principal, CreateShareRequest request) {
        UUID ownerId = requireUserId(principal);
        StoredFile file = storedFileRepository.findByIdAndOwnerId(request.fileId(), ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("File not found"));

        String passwordHash = request.password() != null
                ? passwordEncoder.encode(request.password())
                : null;

        ShareLink shareLink = ShareLink.builder()
                .token(generateToken())
                .file(file)
                .owner(userRepository.getReferenceById(ownerId))
                .passwordHash(passwordHash)
                .expiresAt(request.expiresAt())
                .build();

        ShareLink saved = shareLinkRepository.saveAndFlush(shareLink);
        return ShareLinkResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<ShareLinkResponse> listShares(UserPrincipal principal) {
        UUID ownerId = requireUserId(principal);
        return shareLinkRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId)
                .stream()
                .map(ShareLinkResponse::from)
                .toList();
    }

    @Transactional
    public void revokeShare(UserPrincipal principal, UUID shareId) {
        UUID ownerId = requireUserId(principal);
        ShareLink shareLink = shareLinkRepository.findByIdAndOwnerId(shareId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Share link not found"));
        shareLinkRepository.delete(shareLink);
        shareLinkRepository.flush();
    }

    @Transactional(readOnly = true)
    public PublicShareMetadataResponse getPublicMetadata(String token) {
        ShareLink shareLink = findActiveShareByToken(token);
        return PublicShareMetadataResponse.from(shareLink);
    }

    @Transactional
    public DownloadedFile downloadPublicShare(String token, PublicShareDownloadRequest request) {
        ShareLink shareLink = findActiveShareByToken(token);

        if (shareLink.getPasswordHash() != null) {
            String providedPassword = request != null ? request.password() : null;
            if (providedPassword == null || !passwordEncoder.matches(providedPassword, shareLink.getPasswordHash())) {
                throw new InvalidSharePasswordException("Invalid share password");
            }
        }

        StoredFile file = shareLink.getFile();
        Resource resource = storageProvider.loadAsResource(file.getStorageKey());
        try {
            shareLinkRepository.incrementDownloadCount(shareLink.getId());
        } catch (RuntimeException ex) {
            try {
                resource.getInputStream().close();
            } catch (IOException closeEx) {
                ex.addSuppressed(closeEx);
            }
            throw ex;
        }

        return new DownloadedFile(
                file.getOriginalName(),
                file.getContentType(),
                file.getSizeBytes(),
                resource
        );
    }

    private ShareLink findActiveShareByToken(String token) {
        if (token == null || token.isBlank()) {
            throw new ResourceNotFoundException("Share link not found");
        }
        ShareLink shareLink = shareLinkRepository.findByToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("Share link not found"));
        if (shareLink.getExpiresAt() != null && !shareLink.getExpiresAt().isAfter(Instant.now())) {
            throw new ShareExpiredException("Share link has expired");
        }
        return shareLink;
    }

    private UUID requireUserId(UserPrincipal principal) {
        if (principal == null || principal.getId() == null) {
            throw new InsufficientAuthenticationException("Authentication is required");
        }
        return principal.getId();
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return TOKEN_ENCODER.encodeToString(bytes);
    }
}
