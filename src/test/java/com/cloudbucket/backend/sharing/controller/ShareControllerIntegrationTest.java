package com.cloudbucket.backend.sharing.controller;

import com.cloudbucket.backend.sharing.entity.ShareLink;
import com.cloudbucket.backend.sharing.repository.ShareLinkRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ShareControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ShareLinkRepository shareLinkRepository;

    @Value("${cloudbucket.storage.local-path}")
    private String localStoragePath;

    @AfterEach
    void cleanTestStorageDirectory() throws IOException {
        Path root = Path.of(localStoragePath).toAbsolutePath().normalize();
        if (Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                paths.sorted(Comparator.reverseOrder())
                        .filter(path -> !path.equals(root))
                        .forEach(path -> {
                            try {
                                Files.deleteIfExists(path);
                            } catch (IOException ignored) {
                                // Best-effort test cleanup.
                            }
                        });
            }
        }
    }

    @Test
    void publicShareLifecycleDownloadCountAndCrossUserIsolation() throws Exception {
        String ownerToken = registerUserAndGetToken("Share Owner", "share.owner@example.com");
        String otherToken = registerUserAndGetToken("Other User", "other.share@example.com");

        byte[] content = "public share payload bytes".getBytes(StandardCharsets.UTF_8);
        String fileId = uploadFile(ownerToken, "shared-report.txt", content, null);

        MvcResult createResult = mockMvc.perform(post("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fileId": "%s",
                                  "password": "   "
                                }
                                """.formatted(fileId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.token", notNullValue()))
                .andExpect(jsonPath("$.fileId").value(fileId))
                .andExpect(jsonPath("$.fileName").value("shared-report.txt"))
                .andExpect(jsonPath("$.sizeBytes").value(content.length))
                .andExpect(jsonPath("$.passwordProtected").value(false))
                .andExpect(jsonPath("$.downloadCount").value(0))
                .andExpect(jsonPath("$.createdAt", notNullValue()))
                .andReturn();

        String createBody = createResult.getResponse().getContentAsString();
        String shareToken = JsonPath.read(createBody, "$.token");
        String shareUrl = JsonPath.read(createBody, "$.shareUrl");

        mockMvc.perform(get(shareUrl)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale.invalid.token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value(shareToken))
                .andExpect(jsonPath("$.fileName").value("shared-report.txt"))
                .andExpect(jsonPath("$.contentType").value(MediaType.TEXT_PLAIN_VALUE))
                .andExpect(jsonPath("$.sizeBytes").value(content.length))
                .andExpect(jsonPath("$.passwordProtected").value(false));

        mockMvc.perform(post(shareUrl + "/download")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale.invalid.token"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("shared-report.txt")))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, content.length))
                .andExpect(content().bytes(content));

        mockMvc.perform(get("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].token").value(shareToken))
                .andExpect(jsonPath("$[0].downloadCount").value(1));

        mockMvc.perform(post("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fileId": "%s"
                                }
                                """.formatted(fileId)))
                .andExpect(status().isNotFound());
    }

    @Test
    void passwordProtectedShareEnforcesPasswordAndValidation() throws Exception {
        String token = registerUserAndGetToken("Protected Owner", "protected.owner@example.com");
        byte[] content = "secret document".getBytes(StandardCharsets.UTF_8);
        String fileId = uploadFile(token, "secret.txt", content, null);

        mockMvc.perform(post("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fileId": "%s",
                                  "password": "abc"
                                }
                                """.formatted(fileId)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fileId": "%s",
                                  "expiresAt": "%s"
                                }
                                """.formatted(fileId, Instant.now().minus(1, ChronoUnit.HOURS))))
                .andExpect(status().isBadRequest());

        MvcResult createResult = mockMvc.perform(post("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fileId": "%s",
                                  "password": "share-pass-123",
                                  "expiresAt": "%s"
                                }
                                """.formatted(fileId, Instant.now().plus(1, ChronoUnit.DAYS))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.passwordProtected").value(true))
                .andReturn();

        String shareToken = JsonPath.read(createResult.getResponse().getContentAsString(), "$.token");

        mockMvc.perform(post("/api/v1/public/shares/{token}/download", shareToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/public/shares/{token}/download", shareToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "password": "wrong-password"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/public/shares/{token}/download", shareToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "password": "share-pass-123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(content().bytes(content));
    }

    @Test
    void expiredShareReturnsGone() throws Exception {
        String token = registerUserAndGetToken("Expiry Owner", "expiry.owner@example.com");
        byte[] content = "expiring content".getBytes(StandardCharsets.UTF_8);
        String fileId = uploadFile(token, "expiring.txt", content, null);

        MvcResult createResult = mockMvc.perform(post("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fileId": "%s",
                                  "expiresAt": "%s"
                                }
                                """.formatted(fileId, Instant.now().plus(1, ChronoUnit.HOURS))))
                .andExpect(status().isCreated())
                .andReturn();

        UUID shareId = UUID.fromString(JsonPath.read(createResult.getResponse().getContentAsString(), "$.id"));
        String shareToken = JsonPath.read(createResult.getResponse().getContentAsString(), "$.token");

        ShareLink shareLink = shareLinkRepository.findById(shareId).orElseThrow();
        shareLink.setExpiresAt(Instant.now().minus(1, ChronoUnit.MINUTES));
        shareLinkRepository.saveAndFlush(shareLink);

        mockMvc.perform(get("/api/v1/public/shares/{token}", shareToken))
                .andExpect(status().isGone());

        mockMvc.perform(post("/api/v1/public/shares/{token}/download", shareToken))
                .andExpect(status().isGone());

        mockMvc.perform(get("/api/v1/public/shares/{token}", "nonexistent-token"))
                .andExpect(status().isNotFound());
    }

    @Test
    void revokingShareAndDeletingSharedFileOrFolderAvoidForeignKeyErrors() throws Exception {
        String ownerToken = registerUserAndGetToken("Cleanup Owner", "cleanup.owner@example.com");
        String otherToken = registerUserAndGetToken("Cleanup Other", "cleanup.other@example.com");

        byte[] content = "cleanup bytes".getBytes(StandardCharsets.UTF_8);
        String rootFileId = uploadFile(ownerToken, "root-shared.txt", content, null);

        MvcResult revocableShareResult = mockMvc.perform(post("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fileId": "%s"
                                }
                                """.formatted(rootFileId)))
                .andExpect(status().isCreated())
                .andReturn();
        String revocableShareId = JsonPath.read(revocableShareResult.getResponse().getContentAsString(), "$.id");
        String revocableToken = JsonPath.read(revocableShareResult.getResponse().getContentAsString(), "$.token");

        mockMvc.perform(delete("/api/v1/shares/{shareId}", revocableShareId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/shares/{shareId}", revocableShareId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/public/shares/{token}", revocableToken))
                .andExpect(status().isNotFound());

        MvcResult sharedFileResult = mockMvc.perform(post("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fileId": "%s"
                                }
                                """.formatted(rootFileId)))
                .andExpect(status().isCreated())
                .andReturn();
        String fileShareToken = JsonPath.read(sharedFileResult.getResponse().getContentAsString(), "$.token");

        mockMvc.perform(delete("/api/v1/files/{fileId}", rootFileId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/public/shares/{token}", fileShareToken))
                .andExpect(status().isNotFound());

        MvcResult folderResult = mockMvc.perform(post("/api/v1/folders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Shared Folder"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String folderId = JsonPath.read(folderResult.getResponse().getContentAsString(), "$.id");
        String nestedFileId = uploadFile(ownerToken, "nested-shared.txt", content, folderId);

        MvcResult nestedShareResult = mockMvc.perform(post("/api/v1/shares")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fileId": "%s"
                                }
                                """.formatted(nestedFileId)))
                .andExpect(status().isCreated())
                .andReturn();
        String nestedShareToken = JsonPath.read(nestedShareResult.getResponse().getContentAsString(), "$.token");

        mockMvc.perform(delete("/api/v1/folders/{folderId}", folderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/public/shares/{token}", nestedShareToken))
                .andExpect(status().isNotFound());
    }

    private String registerUserAndGetToken(String fullName, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "%s",
                                  "email": "%s",
                                  "password": "StrongPassword123!"
                                }
                                """.formatted(fullName, email)))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private String uploadFile(String token, String filename, byte[] content, String folderId) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", filename, MediaType.TEXT_PLAIN_VALUE, content);
        var builder = multipart("/api/v1/files/upload")
                .file(file)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (folderId != null) {
            builder.param("folderId", folderId);
        }
        MvcResult result = mockMvc.perform(builder)
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }
}
