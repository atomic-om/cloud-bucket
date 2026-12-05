package com.cloudbucket.backend.storage.controller;

import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.storage.dto.StorageSummaryResponse;
import com.cloudbucket.backend.storage.service.StorageSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/storage")
@RequiredArgsConstructor
public class StorageSummaryController {

    private final StorageSummaryService storageSummaryService;

    @GetMapping("/summary")
    public ResponseEntity<StorageSummaryResponse> getSummary(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(storageSummaryService.getSummary(principal));
    }
}
