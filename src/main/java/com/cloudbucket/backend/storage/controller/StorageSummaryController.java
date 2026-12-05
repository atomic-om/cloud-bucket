package com.cloudbucket.backend.storage.controller;

import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.storage.dto.StorageSummaryResponse;
import com.cloudbucket.backend.storage.service.StorageSummaryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Storage Analytics", description = "Quota utilization and category storage breakdown")
@RestController
@RequestMapping("/api/v1/storage")
@RequiredArgsConstructor
public class StorageSummaryController {

    private final StorageSummaryService storageSummaryService;

    @Operation(summary = "Get quota, usage, counts, and per-category storage breakdown")
    @GetMapping("/summary")
    public ResponseEntity<StorageSummaryResponse> getSummary(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(storageSummaryService.getSummary(principal));
    }
}
