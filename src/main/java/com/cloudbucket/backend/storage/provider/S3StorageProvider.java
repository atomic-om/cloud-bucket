package com.cloudbucket.backend.storage.provider;

import com.cloudbucket.backend.common.exception.ResourceNotFoundException;
import com.cloudbucket.backend.common.exception.StorageException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Service
@ConditionalOnProperty(name = "cloudbucket.storage.provider", havingValue = "s3")
@RequiredArgsConstructor
public class S3StorageProvider implements StorageProvider {

    private final S3Client s3Client;
    private final S3StorageProperties properties;

    @PostConstruct
    void init() {
        String bucket = properties.bucket();
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("cloudbucket.storage.s3.bucket must be configured and non-blank");
        }
        if (!properties.autoCreateBucket()) {
            return;
        }
        try {
            s3Client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
        } catch (NoSuchBucketException ex) {
            createBucket(bucket);
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                createBucket(bucket);
            } else {
                throw new StorageException("Failed to verify S3 bucket availability", ex);
            }
        } catch (SdkException ex) {
            throw new StorageException("Failed to verify S3 bucket availability", ex);
        }
    }

    @Override
    public StoredObjectResult store(InputStream inputStream, String storageKey) {
        String validatedKey = validateStorageKey(storageKey);
        Path tempFile = null;
        try {
            tempFile = Files.createTempFile("cloudbucket-s3-", ".tmp");
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            long sizeBytes;
            try (DigestInputStream digestStream = new DigestInputStream(inputStream, sha256);
                 OutputStream outputStream = Files.newOutputStream(tempFile)) {
                sizeBytes = digestStream.transferTo(outputStream);
            }
            String checksumSha256 = HexFormat.of().formatHex(sha256.digest());

            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(properties.bucket())
                    .key(validatedKey)
                    .contentLength(sizeBytes)
                    .build();
            s3Client.putObject(request, RequestBody.fromFile(tempFile));

            return new StoredObjectResult(validatedKey, sizeBytes, checksumSha256);
        } catch (IOException | NoSuchAlgorithmException | SdkException ex) {
            throw new StorageException("Failed to store file in S3", ex);
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                    // Best-effort temp file cleanup.
                }
            }
        }
    }

    @Override
    public Resource loadAsResource(String storageKey) {
        String validatedKey = validateStorageKey(storageKey);
        try {
            GetObjectRequest request = GetObjectRequest.builder()
                    .bucket(properties.bucket())
                    .key(validatedKey)
                    .build();
            ResponseInputStream<GetObjectResponse> responseStream = s3Client.getObject(request);
            Long contentLength = responseStream.response() != null ? responseStream.response().contentLength() : null;

            return new InputStreamResource(responseStream) {
                @Override
                public long contentLength() throws IOException {
                    return contentLength != null ? contentLength : super.contentLength();
                }
            };
        } catch (NoSuchKeyException ex) {
            throw new ResourceNotFoundException("Stored file not found");
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                throw new ResourceNotFoundException("Stored file not found");
            }
            throw new StorageException("Failed to load file from S3", ex);
        } catch (SdkException ex) {
            throw new StorageException("Failed to load file from S3", ex);
        }
    }

    @Override
    public void deleteIfExists(String storageKey) {
        String validatedKey = validateStorageKey(storageKey);
        try {
            DeleteObjectRequest request = DeleteObjectRequest.builder()
                    .bucket(properties.bucket())
                    .key(validatedKey)
                    .build();
            s3Client.deleteObject(request);
        } catch (SdkException ex) {
            throw new StorageException("Failed to delete file from S3", ex);
        }
    }

    private void createBucket(String bucket) {
        try {
            s3Client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
        } catch (SdkException ex) {
            throw new StorageException("Failed to create S3 bucket", ex);
        }
    }

    private String validateStorageKey(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new StorageException("Storage key must not be blank");
        }
        if (storageKey.startsWith("/") || storageKey.startsWith("\\")
                || storageKey.contains("\\") || storageKey.indexOf('\0') >= 0) {
            throw new StorageException("Invalid storage key path");
        }
        String[] segments = storageKey.split("/", -1);
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                throw new StorageException("Invalid storage key segment");
            }
        }
        return storageKey;
    }
}
