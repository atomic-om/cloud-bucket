package com.cloudbucket.backend.storage.controller;

import com.cloudbucket.backend.common.dto.PageResponse;
import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.storage.dto.FileResponse;
import com.cloudbucket.backend.storage.dto.UpdateFileRequest;
import com.cloudbucket.backend.storage.service.FileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@Tag(name = "Files", description = "Paginated file listing, upload, download, rename/move, and deletion")
@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @Operation(summary = "List paginated files across all folders or inside a specific folder")
    @GetMapping
    public ResponseEntity<PageResponse<FileResponse>> listFiles(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) UUID folderId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction
    ) {
        return ResponseEntity.ok(fileService.listFiles(principal, folderId, page, size, sortBy, direction));
    }

    @Operation(summary = "Upload a file to root or a target folder")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileResponse> uploadFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "folderId", required = false) UUID folderId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(fileService.uploadFile(principal, file, folderId));
    }

    @Operation(summary = "Download an owned file")
    @GetMapping("/{fileId}/download")
    public ResponseEntity<Resource> downloadFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID fileId
    ) {
        return fileService.downloadFile(principal, fileId).toAttachmentResponse();
    }

    @Operation(summary = "Rename or move a file")
    @PatchMapping("/{fileId}")
    public ResponseEntity<FileResponse> updateFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID fileId,
            @Valid @RequestBody UpdateFileRequest request
    ) {
        return ResponseEntity.ok(fileService.updateFile(principal, fileId, request));
    }

    @Operation(summary = "Delete a file and reclaim its storage quota")
    @DeleteMapping("/{fileId}")
    public ResponseEntity<Void> deleteFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID fileId
    ) {
        fileService.deleteFile(principal, fileId);
        return ResponseEntity.noContent().build();
    }
}
