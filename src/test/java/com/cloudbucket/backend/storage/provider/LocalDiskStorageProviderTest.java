package com.cloudbucket.backend.storage.provider;

import com.cloudbucket.backend.common.exception.StorageException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalDiskStorageProviderTest {

    @TempDir
    Path tempDir;

    private LocalDiskStorageProvider storageProvider;

    @BeforeEach
    void setUp() {
        storageProvider = new LocalDiskStorageProvider(tempDir.toString());
        storageProvider.init();
    }

    @Test
    void storeLoadAndDeleteFileWithSha256Checksum() throws IOException, NoSuchAlgorithmException {
        byte[] content = "hello cloudbucket storage".getBytes(StandardCharsets.UTF_8);
        String expectedChecksum = HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(content));

        String storageKey = "user-1/file-1";
        StoredObjectResult result = storageProvider.store(new ByteArrayInputStream(content), storageKey);

        assertEquals(storageKey, result.storageKey());
        assertEquals(content.length, result.sizeBytes());
        assertEquals(expectedChecksum, result.checksumSha256());
        assertTrue(Files.exists(tempDir.resolve(storageKey)));

        Resource resource = storageProvider.loadAsResource(storageKey);
        try (var in = resource.getInputStream()) {
            assertArrayEquals(content, in.readAllBytes());
        }

        storageProvider.deleteIfExists(storageKey);
        assertFalse(Files.exists(tempDir.resolve(storageKey)));
    }

    @Test
    void rejectsPathTraversalAndBlankKeys() {
        byte[] content = "data".getBytes(StandardCharsets.UTF_8);

        assertThrows(StorageException.class,
                () -> storageProvider.store(new ByteArrayInputStream(content), "../escape.txt"));
        assertThrows(StorageException.class,
                () -> storageProvider.store(new ByteArrayInputStream(content), "sub/../../escape.txt"));
        assertThrows(StorageException.class,
                () -> storageProvider.store(new ByteArrayInputStream(content), ""));
        assertThrows(StorageException.class,
                () -> storageProvider.store(new ByteArrayInputStream(content), "."));
        assertThrows(StorageException.class,
                () -> storageProvider.loadAsResource("../escape.txt"));
        assertThrows(StorageException.class,
                () -> storageProvider.deleteIfExists("../escape.txt"));
    }

    @Test
    void loadMissingFileThrowsStorageException() {
        assertThrows(StorageException.class, () -> storageProvider.loadAsResource("missing/object"));
    }
}
