package com.cloudbucket.backend.auth.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;

import java.time.Duration;
import java.util.List;

import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Value("${cloudbucket.storage.default-quota}")
    private DataSize defaultQuota;

    @Value("${cloudbucket.jwt.access-token-expiration}")
    private Duration accessTokenExpiration;

    @Value("${cloudbucket.cors.allowed-origins}")
    private List<String> allowedOrigins;

    @Test
    void registerThenFetchMeThenLoginWithStaleBearerHeader() throws Exception {
        String registerPayload = """
                {
                  "fullName": "  Alice Example  ",
                  "email": "Alice.Example@Example.COM",
                  "password": "StrongPassword123!"
                }
                """;

        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.id", notNullValue()))
                .andExpect(jsonPath("$.user.fullName").value("Alice Example"))
                .andExpect(jsonPath("$.user.email").value("alice.example@example.com"))
                .andExpect(jsonPath("$.user.storageQuota").value(defaultQuota.toBytes()))
                .andExpect(jsonPath("$.user.storageUsed").value(0))
                .andExpect(jsonPath("$.user.createdAt", notNullValue()))
                .andReturn();

        String registerBody = registerResult.getResponse().getContentAsString();
        assertEquals(
                accessTokenExpiration.toSeconds(),
                JsonPath.<Number>read(registerBody, "$.expiresIn").longValue()
        );
        String accessToken = JsonPath.read(registerBody, "$.accessToken");

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.fullName").value("Alice Example"))
                .andExpect(jsonPath("$.email").value("alice.example@example.com"))
                .andExpect(jsonPath("$.storageQuota").value(defaultQuota.toBytes()))
                .andExpect(jsonPath("$.storageUsed").value(0))
                .andExpect(jsonPath("$.createdAt", notNullValue()));

        String loginPayload = """
                {
                  "email": "ALICE.EXAMPLE@example.com",
                  "password": "StrongPassword123!"
                }
                """;

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .header("Authorization", "Bearer stale.invalid.token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value("alice.example@example.com"))
                .andReturn();

        String loginBody = loginResult.getResponse().getContentAsString();
        assertEquals(
                accessTokenExpiration.toSeconds(),
                JsonPath.<Number>read(loginBody, "$.expiresIn").longValue()
        );
    }

    @Test
    void registerDuplicateEmailWithDifferentCasingReturnsConflict() throws Exception {
        String firstPayload = """
                {
                  "fullName": "Bob Example",
                  "email": "bob.example@example.com",
                  "password": "StrongPassword123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstPayload))
                .andExpect(status().isCreated());

        String duplicatePayload = """
                {
                  "fullName": "Bob Example",
                  "email": "BOB.EXAMPLE@Example.COM",
                  "password": "StrongPassword123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicatePayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Email is already registered"));
    }

    @Test
    void registerValidationFailuresReturnBadRequest() throws Exception {
        String shortPaddedFullNamePayload = """
                {
                  "fullName": "  a  ",
                  "email": "short.name@example.com",
                  "password": "StrongPassword123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shortPaddedFullNamePayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.validationErrors.fullName").value("Full name must be between 2 and 100 characters"));

        String oversizedUtf8PasswordPayload = """
                {
                  "fullName": "Emoji Tester",
                  "email": "emoji.password@example.com",
                  "password": "😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oversizedUtf8PasswordPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.validationErrors.passwordWithinBcryptLimit")
                        .value("Password must not exceed 72 bytes"));
    }

    @Test
    void loginWithWrongPasswordReturnsUnauthorized() throws Exception {
        String registerPayload = """
                {
                  "fullName": "Charlie Example",
                  "email": "charlie.example@example.com",
                  "password": "CorrectPassword123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated());

        String wrongPasswordPayload = """
                {
                  "email": "charlie.example@example.com",
                  "password": "WrongPassword123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(wrongPasswordPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void meWithoutTokenOrWithMalformedTokenReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Authentication is required"));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer malformed-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Invalid JWT token"));
    }

    @Test
    void corsPreflightAllowsConfiguredOriginsAndRejectsDisallowedOrigin() throws Exception {
        assertFalse(allowedOrigins.isEmpty());

        for (String origin : allowedOrigins) {
            mockMvc.perform(options("/api/v1/auth/login")
                            .header("Origin", origin)
                            .header("Access-Control-Request-Method", "POST")
                            .header("Access-Control-Request-Headers", "Authorization, Content-Type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", origin))
                    .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        }

        mockMvc.perform(options("/api/v1/auth/login")
                        .header("Origin", "https://disallowed.example.com")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Authorization, Content-Type"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }
}
