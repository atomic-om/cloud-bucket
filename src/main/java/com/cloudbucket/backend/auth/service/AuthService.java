package com.cloudbucket.backend.auth.service;

import com.cloudbucket.backend.auth.dto.AuthResponse;
import com.cloudbucket.backend.auth.dto.LoginRequest;
import com.cloudbucket.backend.auth.dto.RegisterRequest;
import com.cloudbucket.backend.auth.dto.UserResponse;
import com.cloudbucket.backend.auth.entity.User;
import com.cloudbucket.backend.auth.repository.UserRepository;
import com.cloudbucket.backend.common.exception.DuplicateResourceException;
import com.cloudbucket.backend.common.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;

    @Value("${cloudbucket.storage.default-quota}")
    private DataSize defaultQuota;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = normalizeEmail(request.email());

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateResourceException("Email is already registered");
        }

        User user = User.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(request.fullName().trim())
                .storageQuota(defaultQuota.toBytes())
                .build();

        User savedUser;
        try {
            savedUser = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException("Email is already registered");
        }
        String token = jwtService.generateAccessToken(savedUser);

        return AuthResponse.of(token, jwtService.getAccessTokenExpirationSeconds(), savedUser);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());

        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
        );

        if (!(authentication.getPrincipal() instanceof UserPrincipal(User user))) {
            throw new IllegalStateException("Unexpected authentication principal");
        }

        String token = jwtService.generateAccessToken(user);
        return AuthResponse.of(token, jwtService.getAccessTokenExpirationSeconds(), user);
    }

    public UserResponse getCurrentUser(UserPrincipal principal) {
        if (principal == null) {
            throw new InsufficientAuthenticationException("Authentication is required");
        }
        return UserResponse.from(principal.user());
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
