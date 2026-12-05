package com.cloudbucket.backend.web;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WebUiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void staticPagesAndAssetsArePubliclyAccessibleEvenWithStaleToken() throws Exception {
        mockMvc.perform(get("/")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale.invalid.token"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("index.html"));

        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Sign In")));

        mockMvc.perform(get("/share.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Shared File")));

        mockMvc.perform(get("/assets/css/styles.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("--bg-app")));

        mockMvc.perform(get("/assets/js/api.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("apiFetch")));

        mockMvc.perform(get("/assets/js/auth.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("initAuthController")));

        mockMvc.perform(get("/assets/js/drive.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("loadCurrentTab")));

        mockMvc.perform(get("/assets/js/share-page.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("initSharePage")));

        mockMvc.perform(get("/favicon.ico"))
                .andExpect(status().isOk());
    }

    @Test
    void protectedApiEndpointsRemainSecuredAndReturnJsonErrors() throws Exception {
        mockMvc.perform(get("/api/v1/folders"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401));

        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Web UI Tester",
                                  "email": "webui-tester@example.com",
                                  "password": "StrongPassword123!"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        String token = JsonPath.read(registerResult.getResponse().getContentAsString(), "$.accessToken");

        mockMvc.perform(get("/api/v1/nonexistent")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(404));
    }
}
