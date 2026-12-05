package com.cloudbucket.backend.storage.provider;

import com.cloudbucket.backend.common.exception.StorageException;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Component
@ConditionalOnProperty(name = "cloudbucket.storage.provider", havingValue = "local", matchIfMissing = true)
public class LocalDiskStorageProvider implements StorageProvider {

    private final String configuredLocalPath;
    private Path rootPath;

    public LocalDiskStorageProvider(@Value("${cloudbucket.storage.local-path}") String configuredLocalPath) {
        this.configuredLocalPath = configuredLocalPath;
    }

    @PostConstruct
    void init() {
        if (configuredLocalPath == null || configuredLocalPath.isBlank()) {
            throw new IllegalStateException("cloudbucket.storage.local-path must be configured and non-blank");
        }
        try {
            this.rootPath = Path.of(configuredLocalPath).toAbsolutePath().normalize();
            Files.createDirectories(this.rootPath);
        } catch (IOException ex) {
            throw new StorageException("Failed to initialize local storage directory", ex);
        }
    }

    @Override
    public StoredObjectResult store(InputStream inputStream, String storageKey) {
        Path targetPath = resolveSafePath(storageKey);
        try {
            Path parent = targetPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }

            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            long sizeBytes;
            try (DigestInputStream digestStream = new DigestInputStream(inputStream, sha256);
                 OutputStream outputStream = Files.newOutputStream(targetPath, StandardOpenOption.CREATE_NEW)) {
                sizeBytes = digestStream.transferTo(outputStream);
            }
            String checksumSha256 = HexFormat.of().formatHex(sha256.digest());
            return new StoredObjectResult(storageKey, sizeBytes, checksumSha256);
        } catch (IOException | NoSuchAlgorithmException ex) {
            try {
                Files.deleteIfExists(targetPath);
            } catch (IOException ignored) {
                // Best-effort cleanup after failed write.
            }
            throw new StorageException("Failed to store file on disk", ex);
        }
    }

    @Override
    public Resource loadAsResource(String storageKey) {
        Path targetPath = resolveSafePath(storageKey);
        if (!Files.exists(targetPath) || !Files.isRegularFile(targetPath) || !Files.isReadable(targetPath)) {
            throw new StorageException("Stored file is missing or unreadable");
        }
        try {
            Resource resource = new UrlResource(targetPath.toUri());
            if (!resource.exists() || !resource.isReadable()) {
                throw new StorageException("Stored file is missing or unreadable");
            }
            return resource;
        } catch (MalformedURLException ex) {
            throw new StorageException("Failed to load stored file resource", ex);
        }
    }

    @Override
    public void deleteIfExists(String storageKey) {
        Path targetPath = resolveSafePath(storageKey);
        try {
            Files.deleteIfExists(targetPath);
        } catch (IOException ex) {
            throw new StorageException("Failed to delete stored file from disk", ex);
        }
    }

    private Path resolveSafePath(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new StorageException("Storage key must not be blank");
        }
        Path targetPath = rootPath.resolve(storageKey).normalize();
        if (!targetPath.startsWith(rootPath) || targetPath.equals(rootPath)) {
            throw new StorageException("Invalid storage path outside storage root");
        }
        return targetPath;
    }
}
