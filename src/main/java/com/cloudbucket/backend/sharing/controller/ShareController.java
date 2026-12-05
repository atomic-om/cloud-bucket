package com.cloudbucket.backend.sharing.controller;

import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.sharing.dto.CreateShareRequest;
import com.cloudbucket.backend.sharing.dto.ShareLinkResponse;
import com.cloudbucket.backend.sharing.service.ShareService;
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

@RestController
@RequestMapping("/api/v1/shares")
@RequiredArgsConstructor
public class ShareController {

    private final ShareService shareService;

    @PostMapping
    public ResponseEntity<ShareLinkResponse> createShare(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateShareRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(shareService.createShare(principal, request));
    }

    @GetMapping
    public ResponseEntity<List<ShareLinkResponse>> listShares(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(shareService.listShares(principal));
    }

    @DeleteMapping("/{shareId}")
    public ResponseEntity<Void> revokeShare(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID shareId
    ) {
        shareService.revokeShare(principal, shareId);
        return ResponseEntity.noContent().build();
    }
}
