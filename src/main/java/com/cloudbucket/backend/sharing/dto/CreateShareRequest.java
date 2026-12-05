package com.cloudbucket.backend.sharing.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

public record CreateShareRequest(
        @NotNull(message = "File ID is required")
        UUID fileId,
        Instant expiresAt,
        String password
) {
    public CreateShareRequest {
        password = (password != null && !password.isBlank()) ? password : null;
    }

    @AssertTrue(message = "Expiration time must be in the future")
    @JsonIgnore
    public boolean isExpirationValid() {
        return expiresAt == null || expiresAt.isAfter(Instant.now());
    }

    @AssertTrue(message = "Password must be at least 4 characters")
    @JsonIgnore
    public boolean isPasswordMinimumLengthValid() {
        return password == null || password.length() >= 4;
    }

    @AssertTrue(message = "Password must not exceed 72 bytes")
    @JsonIgnore
    public boolean isPasswordWithinBcryptLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
