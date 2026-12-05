package com.cloudbucket.backend.storage.controller;

import com.cloudbucket.backend.common.security.UserPrincipal;
import com.cloudbucket.backend.storage.dto.DownloadedFile;
import com.cloudbucket.backend.storage.dto.FileResponse;
import com.cloudbucket.backend.storage.dto.UpdateFileRequest;
import com.cloudbucket.backend.storage.service.FileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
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

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileResponse> uploadFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "folderId", required = false) UUID folderId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(fileService.uploadFile(principal, file, folderId));
    }

    @GetMapping("/{fileId}/download")
    public ResponseEntity<Resource> downloadFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID fileId
    ) {
        DownloadedFile downloaded = fileService.downloadFile(principal, fileId);

        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(downloaded.contentType());
        } catch (InvalidMediaTypeException ex) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }

        ContentDisposition contentDisposition = ContentDisposition.attachment()
                .filename(downloaded.originalName(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(downloaded.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                .body(downloaded.resource());
    }

    @PatchMapping("/{fileId}")
    public ResponseEntity<FileResponse> updateFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID fileId,
            @Valid @RequestBody UpdateFileRequest request
    ) {
        return ResponseEntity.ok(fileService.updateFile(principal, fileId, request));
    }

    @DeleteMapping("/{fileId}")
    public ResponseEntity<Void> deleteFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @NonNull UUID fileId
    ) {
        fileService.deleteFile(principal, fileId);
        return ResponseEntity.noContent().build();
    }
}
