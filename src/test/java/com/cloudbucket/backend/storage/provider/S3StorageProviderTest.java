package com.cloudbucket.backend.storage.provider;

import com.cloudbucket.backend.common.exception.ResourceNotFoundException;
import com.cloudbucket.backend.common.exception.StorageException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.CreateBucketResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class S3StorageProviderTest {

    private static final String BUCKET = "cloudbucket-test";

    @Mock
    private S3Client s3Client;

    private S3StorageProperties properties;
    private S3StorageProvider provider;

    @BeforeEach
    void setUp() {
        properties = new S3StorageProperties(
                "http://localhost:9000",
                "us-east-1",
                BUCKET,
                "rustfsadmin",
                "rustfsadmin",
                true,
                true
        );
        provider = new S3StorageProvider(s3Client, properties);
    }

    @Test
    void initCreatesBucketWhenMissingAndSkipsWhenExisting() {
        when(s3Client.headBucket(any(HeadBucketRequest.class)))
                .thenThrow(NoSuchBucketException.builder().message("missing").build());
        when(s3Client.createBucket(any(CreateBucketRequest.class)))
                .thenReturn(CreateBucketResponse.builder().build());

        provider.init();

        ArgumentCaptor<CreateBucketRequest> createCaptor = ArgumentCaptor.forClass(CreateBucketRequest.class);
        verify(s3Client).createBucket(createCaptor.capture());
        assertEquals(BUCKET, createCaptor.getValue().bucket());

        S3StorageProvider existingBucketProvider = new S3StorageProvider(s3Client, properties);
        when(s3Client.headBucket(any(HeadBucketRequest.class)))
                .thenReturn(HeadBucketResponse.builder().build());

        existingBucketProvider.init();

        verify(s3Client, never()).createBucket(CreateBucketRequest.builder().bucket("other").build());
        verify(s3Client).createBucket(any(CreateBucketRequest.class));
    }

    @Test
    void storeStreamsBytesComputesSha256AndUploadsToS3() throws NoSuchAlgorithmException, IOException {
        byte[] content = "cloudbucket s3 streaming payload".getBytes(StandardCharsets.UTF_8);
        String expectedChecksum = HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(content));

        final byte[][] capturedUploadBytes = new byte[1][];
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenAnswer(invocation -> {
            RequestBody body = invocation.getArgument(1);
            try (var stream = body.contentStreamProvider().newStream()) {
                capturedUploadBytes[0] = stream.readAllBytes();
            }
            return PutObjectResponse.builder().build();
        });

        String key = "user-1/object-1";
        StoredObjectResult result = provider.store(new ByteArrayInputStream(content), key);

        assertEquals(key, result.storageKey());
        assertEquals(content.length, result.sizeBytes());
        assertEquals(expectedChecksum, result.checksumSha256());
        assertArrayEquals(content, capturedUploadBytes[0]);

        ArgumentCaptor<PutObjectRequest> requestCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(requestCaptor.capture(), any(RequestBody.class));
        assertEquals(BUCKET, requestCaptor.getValue().bucket());
        assertEquals(key, requestCaptor.getValue().key());
        assertEquals(content.length, requestCaptor.getValue().contentLength());
    }

    @Test
    void loadAsResourceReturnsInputStreamResourceWithContentLengthAndMapsNoSuchKey() throws IOException {
        byte[] content = "downloaded s3 payload".getBytes(StandardCharsets.UTF_8);
        ResponseInputStream<GetObjectResponse> responseStream = new ResponseInputStream<>(
                GetObjectResponse.builder().contentLength((long) content.length).build(),
                AbortableInputStream.create(new ByteArrayInputStream(content))
        );

        String key = "user-1/object-2";
        when(s3Client.getObject(any(GetObjectRequest.class))).thenReturn(responseStream);

        Resource resource = provider.loadAsResource(key);
        assertInstanceOf(InputStreamResource.class, resource);
        assertEquals(content.length, resource.contentLength());
        try (var in = resource.getInputStream()) {
            assertArrayEquals(content, in.readAllBytes());
        }

        ArgumentCaptor<GetObjectRequest> getCaptor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(s3Client).getObject(getCaptor.capture());
        assertEquals(BUCKET, getCaptor.getValue().bucket());
        assertEquals(key, getCaptor.getValue().key());

        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().message("not found").build());
        assertThrows(ResourceNotFoundException.class, () -> provider.loadAsResource("user-1/missing"));
    }

    @Test
    void deleteIfExistsSendsDeleteRequestAndRejectsInvalidKeys() {
        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenReturn(DeleteObjectResponse.builder().build());

        String key = "user-1/object-3";
        provider.deleteIfExists(key);

        ArgumentCaptor<DeleteObjectRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(deleteCaptor.capture());
        assertEquals(BUCKET, deleteCaptor.getValue().bucket());
        assertEquals(key, deleteCaptor.getValue().key());

        assertThrows(StorageException.class, () -> provider.deleteIfExists(""));
        assertThrows(StorageException.class, () -> provider.deleteIfExists("/leading-slash"));
        assertThrows(StorageException.class, () -> provider.deleteIfExists("../escape"));
        assertThrows(StorageException.class, () -> provider.deleteIfExists("a/../b"));
        assertThrows(StorageException.class, () -> provider.store(new ByteArrayInputStream(new byte[1]), "../bad"));
        assertThrows(StorageException.class, () -> provider.loadAsResource("/bad"));
    }
}
