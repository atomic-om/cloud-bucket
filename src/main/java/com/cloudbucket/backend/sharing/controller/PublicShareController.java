package com.cloudbucket.backend.sharing.controller;

import com.cloudbucket.backend.sharing.dto.PublicShareDownloadRequest;
import com.cloudbucket.backend.sharing.dto.PublicShareMetadataResponse;
import com.cloudbucket.backend.sharing.service.ShareService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Public Shares", description = "Anonymous access to shared file metadata and downloads")
@RestController
@RequestMapping("/api/v1/public/shares")
@RequiredArgsConstructor
public class PublicShareController {

    private final ShareService shareService;

    @Operation(summary = "Get public metadata for a share token")
    @SecurityRequirements
    @GetMapping("/{token}")
    public ResponseEntity<PublicShareMetadataResponse> getPublicMetadata(
            @PathVariable @NonNull String token
    ) {
        return ResponseEntity.ok(shareService.getPublicMetadata(token));
    }

    @Operation(summary = "Download a shared file using its public token and optional password")
    @SecurityRequirements
    @PostMapping("/{token}/download")
    public ResponseEntity<Resource> downloadPublicShare(
            @PathVariable @NonNull String token,
            @RequestBody(required = false) PublicShareDownloadRequest request
    ) {
        return shareService.downloadPublicShare(token, request).toAttachmentResponse();
    }
}
