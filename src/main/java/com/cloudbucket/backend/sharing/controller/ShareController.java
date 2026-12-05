package com.cloudbucket.backend.sharing.controller;

import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.sharing.dto.CreateShareRequest;
import com.cloudbucket.backend.sharing.dto.ShareLinkResponse;
import com.cloudbucket.backend.sharing.service.ShareService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Tag(name = "Sharing", description = "Authenticated management of public file share links")
@RestController
@RequestMapping("/api/v1/shares")
@RequiredArgsConstructor
public class ShareController {

    private final ShareService shareService;

    @Operation(summary = "Create a public share link for an owned file")
    @PostMapping
    public ResponseEntity<ShareLinkResponse> createShare(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateShareRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(shareService.createShare(principal, request));
    }

    @Operation(summary = "List share links created by the authenticated user")
    @GetMapping
    public ResponseEntity<List<ShareLinkResponse>> listShares(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(shareService.listShares(principal));
    }

    @Operation(summary = "Revoke an existing share link")
    @DeleteMapping("/{shareId}")
    public ResponseEntity<Void> revokeShare(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID shareId
    ) {
        shareService.revokeShare(principal, shareId);
        return ResponseEntity.noContent().build();
    }
}
