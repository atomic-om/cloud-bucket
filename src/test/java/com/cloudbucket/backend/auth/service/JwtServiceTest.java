package com.cloudbucket.backend.auth.service;

import com.cloudbucket.backend.auth.entity.User;
import com.cloudbucket.backend.common.security.UserPrincipal;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.unit.DataSize;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static String testSecret;
    private static Duration testExpiration;
    private static long defaultQuotaBytes;

    private JwtService jwtService;
    private SecretKey secretKey;
    private User user;
    private UserPrincipal userPrincipal;

    @BeforeAll
    static void loadTestProperties() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties properties = Objects.requireNonNull(yaml.getObject(), "Test application.yml properties must load");
        testSecret = Objects.requireNonNull(properties.getProperty("cloudbucket.jwt.secret"));
        testExpiration = DurationStyle.detectAndParse(
                Objects.requireNonNull(properties.getProperty("cloudbucket.jwt.access-token-expiration"))
        );
        defaultQuotaBytes = DataSize.parse(
                Objects.requireNonNull(properties.getProperty("cloudbucket.storage.default-quota"))
        ).toBytes();
    }

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secret", testSecret);
        ReflectionTestUtils.setField(jwtService, "accessTokenExpiration", testExpiration);
        jwtService.init();

        secretKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(testSecret));
        user = User.builder()
                .id(UUID.randomUUID())
                .email("alice@example.com")
                .passwordHash("hashed-password")
                .fullName("Alice Example")
                .storageQuota(defaultQuotaBytes)
                .build();
        userPrincipal = new UserPrincipal(user);
    }

    @Test
    void generateAccessTokenAndValidateClaims() {
        String token = jwtService.generateAccessToken(user);

        assertNotNull(token);
        assertEquals(user.getEmail(), jwtService.extractEmail(token));
        assertEquals(user.getId(), jwtService.extractUserId(token));
        assertTrue(jwtService.isTokenValid(token, userPrincipal));
        assertEquals(testExpiration.toSeconds(), jwtService.getAccessTokenExpirationSeconds());
    }

    @Test
    void extractClaimsAndValidateThrowExpiredJwtExceptionForExpiredToken() {
        Instant now = Instant.now();
        String expiredToken = Jwts.builder()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .issuedAt(Date.from(now.minusSeconds(120)))
                .expiration(Date.from(now.minusSeconds(60)))
                .signWith(secretKey)
                .compact();

        assertThrows(ExpiredJwtException.class, () -> jwtService.extractClaims(expiredToken));
        assertThrows(ExpiredJwtException.class, () -> jwtService.isTokenValid(expiredToken, userPrincipal));
    }

    @Test
    void isTokenValidReturnsFalseWhenExpirationClaimIsMissing() {
        String tokenWithoutExp = Jwts.builder()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .issuedAt(Date.from(Instant.now()))
                .signWith(secretKey)
                .compact();

        Claims claims = jwtService.extractClaims(tokenWithoutExp);
        assertFalse(jwtService.isTokenValid(claims, userPrincipal));
        assertFalse(jwtService.isTokenValid(tokenWithoutExp, userPrincipal));
    }

    @Test
    void isTokenValidReturnsFalseForDifferentUser() {
        String token = jwtService.generateAccessToken(user);

        User otherUser = User.builder()
                .id(UUID.randomUUID())
                .email("bob@example.com")
                .passwordHash("hashed-password")
                .fullName("Bob Example")
                .storageQuota(defaultQuotaBytes)
                .build();

        assertFalse(jwtService.isTokenValid(token, new UserPrincipal(otherUser)));
    }

    @Test
    void initThrowsOnBlankSecret() {
        JwtService invalidService = new JwtService();
        ReflectionTestUtils.setField(invalidService, "secret", "   ");
        ReflectionTestUtils.setField(invalidService, "accessTokenExpiration", testExpiration);

        assertThrows(IllegalStateException.class, invalidService::init);
    }

    @Test
    void initThrowsOnShortBase64Secret() {
        String shortSecret = Base64.getEncoder()
                .encodeToString("too-short-secret-key".getBytes(StandardCharsets.UTF_8));
        JwtService invalidService = new JwtService();
        ReflectionTestUtils.setField(invalidService, "secret", shortSecret);
        ReflectionTestUtils.setField(invalidService, "accessTokenExpiration", testExpiration);

        assertThrows(IllegalStateException.class, invalidService::init);
    }

    @Test
    void initThrowsOnZeroOrNegativeExpiration() {
        JwtService zeroExpirationService = new JwtService();
        ReflectionTestUtils.setField(zeroExpirationService, "secret", testSecret);
        ReflectionTestUtils.setField(zeroExpirationService, "accessTokenExpiration", Duration.ZERO);

        assertThrows(IllegalStateException.class, zeroExpirationService::init);

        JwtService negativeExpirationService = new JwtService();
        ReflectionTestUtils.setField(negativeExpirationService, "secret", testSecret);
        ReflectionTestUtils.setField(negativeExpirationService, "accessTokenExpiration", Duration.ofMinutes(-5));

        assertThrows(IllegalStateException.class, negativeExpirationService::init);
    }
}
