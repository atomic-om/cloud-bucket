package com.cloudbucket.backend.storage.controller;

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
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SearchAndSummaryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Value("${cloudbucket.storage.local-path}")
    private String localStoragePath;

    @Value("${cloudbucket.storage.default-quota}")
    private DataSize defaultQuota;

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
    void paginatedFilesListingSupportsRootSubfolderSortingAndValidation() throws Exception {
        String ownerToken = registerUserAndGetToken("Paging Owner", "paging.owner@example.com");
        String otherToken = registerUserAndGetToken("Paging Other", "paging.other@example.com");

        String folderId = createFolder(ownerToken, "Reports");

        uploadFile(ownerToken, "alpha.txt", MediaType.TEXT_PLAIN_VALUE, "a".getBytes(StandardCharsets.UTF_8), null);
        uploadFile(ownerToken, "charlie.txt", MediaType.TEXT_PLAIN_VALUE, "ccc".getBytes(StandardCharsets.UTF_8), null);
        uploadFile(ownerToken, "bravo.txt", MediaType.TEXT_PLAIN_VALUE, "bb".getBytes(StandardCharsets.UTF_8), null);
        uploadFile(ownerToken, "inside.txt", MediaType.TEXT_PLAIN_VALUE, "inside".getBytes(StandardCharsets.UTF_8), folderId);

        mockMvc.perform(get("/api/v1/files")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(4)))
                .andExpect(jsonPath("$.items[0].originalName").value("inside.txt"))
                .andExpect(jsonPath("$.totalElements").value(4));

        mockMvc.perform(get("/api/v1/files")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("page", "0")
                        .param("size", "2")
                        .param("sortBy", "originalName")
                        .param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].originalName").value("alpha.txt"))
                .andExpect(jsonPath("$.items[1].originalName").value("bravo.txt"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false));

        mockMvc.perform(get("/api/v1/files")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("page", "1")
                        .param("size", "2")
                        .param("sortBy", "originalName")
                        .param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].originalName").value("charlie.txt"))
                .andExpect(jsonPath("$.items[1].originalName").value("inside.txt"))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true));

        mockMvc.perform(get("/api/v1/files")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("folderId", folderId)
                        .param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].originalName").value("inside.txt"));

        mockMvc.perform(get("/api/v1/files")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("sortBy", "passwordHash"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/files")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("direction", "sideways"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/files")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherToken)
                        .param("folderId", folderId))
                .andExpect(status().isNotFound());
    }

    @Test
    void unifiedSearchFiltersTypesEscapesLikeWildcardsAndIsolatesUsers() throws Exception {
        String ownerToken = registerUserAndGetToken("Search Owner", "search.owner@example.com");
        String otherToken = registerUserAndGetToken("Search Other", "search.other@example.com");

        createFolder(ownerToken, "Annual Reports");
        createFolder(ownerToken, "Vacation");

        uploadFile(ownerToken, "100%_report.txt", MediaType.TEXT_PLAIN_VALUE, "exact".getBytes(StandardCharsets.UTF_8), null);
        uploadFile(ownerToken, "1000x_report.txt", MediaType.TEXT_PLAIN_VALUE, "wildcard".getBytes(StandardCharsets.UTF_8), null);
        uploadFile(ownerToken, "a_b.txt", MediaType.TEXT_PLAIN_VALUE, "underscore".getBytes(StandardCharsets.UTF_8), null);
        uploadFile(ownerToken, "axb.txt", MediaType.TEXT_PLAIN_VALUE, "not-underscore".getBytes(StandardCharsets.UTF_8), null);
        uploadFile(ownerToken, "report-photo.png", MediaType.IMAGE_PNG_VALUE, "png".getBytes(StandardCharsets.UTF_8), null);
        uploadFile(ownerToken, "report-spec.pdf", MediaType.APPLICATION_PDF_VALUE, "pdf".getBytes(StandardCharsets.UTF_8), null);

        mockMvc.perform(get("/api/v1/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("q", "REPORT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("REPORT"))
                .andExpect(jsonPath("$.folders", hasSize(1)))
                .andExpect(jsonPath("$.folders[0].name").value("Annual Reports"))
                .andExpect(jsonPath("$.files.totalElements").value(4));

        mockMvc.perform(get("/api/v1/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("q", "100%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.files.items", hasSize(1)))
                .andExpect(jsonPath("$.files.items[0].originalName").value("100%_report.txt"));

        mockMvc.perform(get("/api/v1/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("q", "a_b"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.files.items", hasSize(1)))
                .andExpect(jsonPath("$.files.items[0].originalName").value("a_b.txt"));

        mockMvc.perform(get("/api/v1/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("q", "report")
                        .param("type", "images"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.folders", hasSize(0)))
                .andExpect(jsonPath("$.files.items", hasSize(1)))
                .andExpect(jsonPath("$.files.items[0].originalName").value("report-photo.png"));

        mockMvc.perform(get("/api/v1/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("q", "report")
                        .param("type", "documents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.folders", hasSize(0)))
                .andExpect(jsonPath("$.files.totalElements").value(3));

        mockMvc.perform(get("/api/v1/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("q", "report")
                        .param("type", "folders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.folders", hasSize(1)))
                .andExpect(jsonPath("$.files.items", hasSize(0)))
                .andExpect(jsonPath("$.files.totalElements").value(0));

        mockMvc.perform(get("/api/v1/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("q", "   "))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("q", "report")
                        .param("type", "archives"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherToken)
                        .param("q", "report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.folders", hasSize(0)))
                .andExpect(jsonPath("$.files.totalElements").value(0));
    }

    @Test
    void storageSummaryCalculatesQuotaCountsAndCategoryBreakdown() throws Exception {
        String token = registerUserAndGetToken("Summary Owner", "summary.owner@example.com");
        long expectedQuota = defaultQuota.toBytes();

        mockMvc.perform(get("/api/v1/storage/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storageQuota").value(expectedQuota))
                .andExpect(jsonPath("$.storageUsed").value(0))
                .andExpect(jsonPath("$.storageRemaining").value(expectedQuota))
                .andExpect(jsonPath("$.usagePercentage").value(0.0))
                .andExpect(jsonPath("$.totalFiles").value(0))
                .andExpect(jsonPath("$.totalFolders").value(0))
                .andExpect(jsonPath("$.categories", hasSize(5)));

        String folderId = createFolder(token, "Media");
        byte[] imageBytes = new byte[120];
        byte[] pdfBytes = new byte[80];
        byte[] videoBytes = new byte[200];
        byte[] audioBytes = new byte[50];
        byte[] binBytes = new byte[30];
        long totalBytes = 120L + 80L + 200L + 50L + 30L;

        String imageId = uploadFile(token, "cover.png", MediaType.IMAGE_PNG_VALUE, imageBytes, folderId);
        uploadFile(token, "manual.pdf", MediaType.APPLICATION_PDF_VALUE, pdfBytes, null);
        uploadFile(token, "clip.mp4", "video/mp4", videoBytes, folderId);
        uploadFile(token, "track.mp3", "audio/mpeg", audioBytes, null);
        uploadFile(token, "archive.bin", MediaType.APPLICATION_OCTET_STREAM_VALUE, binBytes, null);

        mockMvc.perform(get("/api/v1/storage/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storageUsed").value(totalBytes))
                .andExpect(jsonPath("$.storageRemaining").value(expectedQuota - totalBytes))
                .andExpect(jsonPath("$.totalFiles").value(5))
                .andExpect(jsonPath("$.totalFolders").value(1))
                .andExpect(jsonPath("$.categories[?(@.category == 'IMAGES')].fileCount").value(1))
                .andExpect(jsonPath("$.categories[?(@.category == 'IMAGES')].totalBytes").value(120))
                .andExpect(jsonPath("$.categories[?(@.category == 'DOCUMENTS')].fileCount").value(1))
                .andExpect(jsonPath("$.categories[?(@.category == 'DOCUMENTS')].totalBytes").value(80))
                .andExpect(jsonPath("$.categories[?(@.category == 'VIDEOS')].fileCount").value(1))
                .andExpect(jsonPath("$.categories[?(@.category == 'VIDEOS')].totalBytes").value(200))
                .andExpect(jsonPath("$.categories[?(@.category == 'AUDIO')].fileCount").value(1))
                .andExpect(jsonPath("$.categories[?(@.category == 'AUDIO')].totalBytes").value(50))
                .andExpect(jsonPath("$.categories[?(@.category == 'OTHER')].fileCount").value(1))
                .andExpect(jsonPath("$.categories[?(@.category == 'OTHER')].totalBytes").value(30));

        mockMvc.perform(delete("/api/v1/files/{fileId}", imageId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/storage/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storageUsed").value(totalBytes - 120L))
                .andExpect(jsonPath("$.storageRemaining").value(expectedQuota - (totalBytes - 120L)))
                .andExpect(jsonPath("$.totalFiles").value(4))
                .andExpect(jsonPath("$.categories[?(@.category == 'IMAGES')].fileCount").value(0))
                .andExpect(jsonPath("$.categories[?(@.category == 'IMAGES')].totalBytes").value(0));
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

    private String createFolder(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/folders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s"
                                }
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private String uploadFile(String token, String filename, String contentType, byte[] content, String folderId)
            throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", filename, contentType, content);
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
