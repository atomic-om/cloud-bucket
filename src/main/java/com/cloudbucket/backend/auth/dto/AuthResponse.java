package com.cloudbucket.backend.auth.dto;

import com.cloudbucket.backend.auth.entity.User;

public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        UserResponse user
) {
    public static AuthResponse of(String accessToken, long expiresIn, User user) {
        return new AuthResponse(accessToken, "Bearer", expiresIn, UserResponse.from(user));
    }
}
