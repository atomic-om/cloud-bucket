package com.cloudbucket.backend.storage.service;

import com.cloudbucket.backend.common.exception.BadRequestException;
import com.cloudbucket.backend.common.security.UserPrincipal;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import java.util.UUID;

final class StorageNameUtils {

    private static final int MAX_NAME_LENGTH = 255;
    private static final int MAX_CONTENT_TYPE_LENGTH = 150;
    private static final int MIN_PAGE_SIZE = 1;
    private static final int MAX_PAGE_SIZE = 100;

    private StorageNameUtils() {
    }

    static UUID requireUserId(UserPrincipal principal) {
        if (principal == null || principal.getId() == null) {
            throw new InsufficientAuthenticationException("Authentication is required");
        }
        return principal.getId();
    }

    static String validateItemName(String rawName, String itemLabel) {
        if (rawName == null) {
            throw new BadRequestException(itemLabel + " name is required");
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw new BadRequestException(itemLabel + " name must be between 1 and 255 characters");
        }
        if (".".equals(trimmed) || "..".equals(trimmed)
                || trimmed.contains("/") || trimmed.contains("\\") || trimmed.indexOf('\0') >= 0) {
            throw new BadRequestException(itemLabel + " name contains invalid characters");
        }
        return trimmed;
    }

    static String sanitizeFilename(String rawFilename) {
        if (rawFilename == null) {
            throw new BadRequestException("File name is required");
        }
        int lastForwardSlash = rawFilename.lastIndexOf('/');
        int lastBackwardSlash = rawFilename.lastIndexOf('\\');
        int lastSeparator = Math.max(lastForwardSlash, lastBackwardSlash);
        String baseName = lastSeparator >= 0 ? rawFilename.substring(lastSeparator + 1) : rawFilename;
        return validateItemName(baseName, "File");
    }

    static String normalizeContentType(String rawContentType) {
        if (rawContentType == null || rawContentType.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
        String trimmed = rawContentType.trim();
        if (trimmed.length() > MAX_CONTENT_TYPE_LENGTH) {
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
        try {
            return MediaType.parseMediaType(trimmed).toString();
        } catch (InvalidMediaTypeException ex) {
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
    }

    static Pageable createPageable(int page, int size, Sort sort) {
        if (page < 0) {
            throw new BadRequestException("Page index must not be negative");
        }
        int clampedSize = Math.clamp(size, MIN_PAGE_SIZE, MAX_PAGE_SIZE);
        return PageRequest.of(page, clampedSize, sort);
    }

    static String escapeLikeWildcards(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
