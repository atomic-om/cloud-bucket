package com.cloudbucket.backend.storage.controller;

import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.storage.dto.CreateFolderRequest;
import com.cloudbucket.backend.storage.dto.FolderContentsResponse;
import com.cloudbucket.backend.storage.dto.FolderSummaryResponse;
import com.cloudbucket.backend.storage.dto.UpdateFolderRequest;
import com.cloudbucket.backend.storage.service.FolderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/folders")
@RequiredArgsConstructor
public class FolderController {

    private final FolderService folderService;

    @PostMapping
    public ResponseEntity<FolderSummaryResponse> createFolder(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateFolderRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(folderService.createFolder(principal, request));
    }

    @GetMapping
    public ResponseEntity<FolderContentsResponse> getRootContents(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(folderService.getRootContents(principal));
    }

    @GetMapping("/{folderId}")
    public ResponseEntity<FolderContentsResponse> getFolderContents(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID folderId
    ) {
        return ResponseEntity.ok(folderService.getFolderContents(principal, folderId));
    }

    @PatchMapping("/{folderId}")
    public ResponseEntity<FolderSummaryResponse> updateFolder(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID folderId,
            @Valid @RequestBody UpdateFolderRequest request
    ) {
        return ResponseEntity.ok(folderService.updateFolder(principal, folderId, request));
    }

    @DeleteMapping("/{folderId}")
    public ResponseEntity<Void> deleteFolder(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID folderId
    ) {
        folderService.deleteFolder(principal, folderId);
        return ResponseEntity.noContent().build();
    }
}
