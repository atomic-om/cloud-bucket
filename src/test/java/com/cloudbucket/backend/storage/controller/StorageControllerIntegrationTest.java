package com.cloudbucket.backend.storage.controller;

import com.cloudbucket.backend.auth.entity.User;
import com.cloudbucket.backend.auth.repository.UserRepository;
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
import java.util.Comparator;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StorageControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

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
    void folderCrudBreadcrumbsMoveCycleAndRecursiveDelete() throws Exception {
        String token = registerUserAndGetToken("Folder Owner", "folder.owner@example.com");

        MvcResult rootCreateResult = mockMvc.perform(post("/api/v1/folders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "  Documents  "
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Documents"))
                .andExpect(jsonPath("$.parentId").value(nullValue()))
                .andReturn();
        String docsId = JsonPath.read(rootCreateResult.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(post("/api/v1/folders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "documents"
                                }
                                """))
                .andExpect(status().isConflict());

        MvcResult subCreateResult = mockMvc.perform(post("/api/v1/folders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Projects",
                                  "parentId": "%s"
                                }
                                """.formatted(docsId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").value(docsId))
                .andReturn();
        String projectsId = JsonPath.read(subCreateResult.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(post("/api/v1/folders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "bad/name"
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/folders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": ".."
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/folders/{folderId}", projectsId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.folder.id").value(projectsId))
                .andExpect(jsonPath("$.breadcrumbs", hasSize(2)))
                .andExpect(jsonPath("$.breadcrumbs[0].id").value(docsId))
                .andExpect(jsonPath("$.breadcrumbs[0].name").value("Documents"))
                .andExpect(jsonPath("$.breadcrumbs[1].id").value(projectsId))
                .andExpect(jsonPath("$.breadcrumbs[1].name").value("Projects"));

        mockMvc.perform(patch("/api/v1/folders/{folderId}", docsId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "parentId": "%s"
                                }
                                """.formatted(projectsId)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/folders/{folderId}", projectsId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Renamed Projects",
                                  "moveToRoot": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed Projects"))
                .andExpect(jsonPath("$.parentId").value(nullValue()));

        byte[] payload = "project spec content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file", "spec.txt", MediaType.TEXT_PLAIN_VALUE, payload
        );

        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(file)
                        .param("folderId", projectsId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/v1/folders/{folderId}", projectsId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/folders/{folderId}", projectsId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storageUsed").value(0));
    }

    @Test
    void fileUploadDownloadRenameMoveDeleteAndQuotaEnforcement() throws Exception {
        String token = registerUserAndGetToken("File Owner", "file.owner@example.com");

        MvcResult folderResult = mockMvc.perform(post("/api/v1/folders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Archive"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String archiveId = JsonPath.read(folderResult.getResponse().getContentAsString(), "$.id");

        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "empty.txt", MediaType.TEXT_PLAIN_VALUE, new byte[0]
        );
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(emptyFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest());

        byte[] content = "important binary-ish text".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile dirtyPathFile = new MockMultipartFile(
                "file", "../../secret/notes.txt", MediaType.TEXT_PLAIN_VALUE, content
        );

        MvcResult uploadResult = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(dirtyPathFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.originalName").value("notes.txt"))
                .andExpect(jsonPath("$.sizeBytes").value(content.length))
                .andExpect(jsonPath("$.checksumSha256", notNullValue()))
                .andExpect(jsonPath("$.folderId").value(nullValue()))
                .andReturn();
        String fileId = JsonPath.read(uploadResult.getResponse().getContentAsString(), "$.id");

        MockMultipartFile duplicateCaseFile = new MockMultipartFile(
                "file", "NOTES.TXT", MediaType.TEXT_PLAIN_VALUE, content
        );
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(duplicateCaseFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/files/{fileId}/download", fileId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("notes.txt")))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, content.length))
                .andExpect(content().bytes(content));

        mockMvc.perform(patch("/api/v1/files/{fileId}", fileId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "archived-notes.txt",
                                  "folderId": "%s"
                                }
                                """.formatted(archiveId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.originalName").value("archived-notes.txt"))
                .andExpect(jsonPath("$.folderId").value(archiveId));

        User owner = userRepository.findByEmail("file.owner@example.com").orElseThrow();
        owner.setStorageQuota(content.length);
        userRepository.saveAndFlush(owner);

        MockMultipartFile overQuotaFile = new MockMultipartFile(
                "file", "too-big.txt", MediaType.TEXT_PLAIN_VALUE, "x".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(overQuotaFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isContentTooLarge());

        mockMvc.perform(delete("/api/v1/files/{fileId}", fileId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        MvcResult meResult = mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(0L, JsonPath.<Number>read(meResult.getResponse().getContentAsString(), "$.storageUsed").longValue());
    }

    @Test
    void enforcesAuthenticationAndCrossUserIsolation() throws Exception {
        mockMvc.perform(get("/api/v1/folders")).andExpect(status().isUnauthorized());

        String ownerToken = registerUserAndGetToken("User One", "user.one@example.com");
        String otherToken = registerUserAndGetToken("User Two", "user.two@example.com");

        MvcResult folderResult = mockMvc.perform(post("/api/v1/folders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Private"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String folderId = JsonPath.read(folderResult.getResponse().getContentAsString(), "$.id");

        MockMultipartFile file = new MockMultipartFile(
                "file", "secret.txt", MediaType.TEXT_PLAIN_VALUE, "top secret".getBytes(StandardCharsets.UTF_8)
        );
        MvcResult fileResult = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(file)
                        .param("folderId", folderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isCreated())
                .andReturn();
        String fileId = JsonPath.read(fileResult.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(get("/api/v1/folders/{folderId}", folderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/files/{fileId}/download", fileId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/folders/{folderId}", folderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/folders/{folderId}", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void malformedOrNonMultipartUploadReturnsClientError() throws Exception {
        String token = registerUserAndGetToken("Multipart Tester", "multipart.tester@example.com");

        mockMvc.perform(post("/api/v1/files/upload")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .content("not-a-valid-multipart-payload"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(post("/api/v1/files/upload")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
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
}
