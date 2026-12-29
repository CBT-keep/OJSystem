package com.oj.server.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtUtilsTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private static final String OTHER_SECRET = "fedcba9876543210fedcba9876543210";

    private static JwtUtils jwtUtils(String secret, String issuer, Duration ttl) {
        JwtProperties properties = new JwtProperties();
        properties.setSecret(secret);
        properties.setIssuer(issuer);
        properties.setAccessTokenTtl(ttl);
        return new JwtUtils(properties);
    }

    private static JwtUtils defaultJwtUtils() {
        return jwtUtils(SECRET, "oj-server", Duration.ofMinutes(30));
    }

    @Test
    void generateTokenWritesRequiredClaimsAndPinsHs256() {
        JwtUtils utils = defaultJwtUtils();
        String familyId = UUID.randomUUID().toString();

        String token = utils.generateToken(42L, familyId);

        Claims claims = utils.parseToken(token);
        assertEquals("42", claims.getSubject());
        assertEquals(familyId, claims.get("sid", String.class));
        assertEquals("oj-server", claims.getIssuer());
        assertNotNull(claims.getId());
        assertNotNull(claims.getIssuedAt());
        assertNotNull(claims.getExpiration());
        assertEquals(1800,
                Duration.between(claims.getIssuedAt().toInstant(), claims.getExpiration().toInstant()).getSeconds());
        assertFalse(claims.containsKey("username"));
        assertFalse(claims.containsKey("role"));

        String headerJson = new String(
                Base64.getUrlDecoder().decode(token.split("\\.")[0]), StandardCharsets.UTF_8);
        assertTrue(headerJson.contains("\"alg\":\"HS256\""), "JWT header 应固定为 HS256: " + headerJson);
    }

    @Test
    void validateRejectsTokenSignedWithAnotherKey() {
        JwtUtils other = jwtUtils(OTHER_SECRET, "oj-server", Duration.ofMinutes(30));
        String token = other.generateToken(1L, UUID.randomUUID().toString());

        assertThrows(JwtException.class, () -> defaultJwtUtils().parseToken(token));
        assertFalse(defaultJwtUtils().validate(token));
    }

    @Test
    void validateRejectsTamperedToken() {
        JwtUtils utils = defaultJwtUtils();
        String token = utils.generateToken(1L, UUID.randomUUID().toString());
        String tampered = token.substring(0, token.length() - 1) + (token.endsWith("a") ? "b" : "a");

        assertFalse(utils.validate(tampered));
    }

    @Test
    void parseRejectsExpiredToken() {
        JwtUtils expiredUtils = jwtUtils(SECRET, "oj-server", Duration.ofMinutes(-5));
        String token = expiredUtils.generateToken(1L, UUID.randomUUID().toString());

        assertThrows(ExpiredJwtException.class, () -> defaultJwtUtils().parseToken(token));
    }

    @Test
    void parseRejectsWrongIssuer() {
        JwtUtils otherIssuer = jwtUtils(SECRET, "other-service", Duration.ofMinutes(30));
        String token = otherIssuer.generateToken(1L, UUID.randomUUID().toString());

        assertThrows(JwtException.class, () -> defaultJwtUtils().parseToken(token));
    }

    @Test
    void constructorRejectsShortSecret() {
        assertThrows(IllegalStateException.class,
                () -> jwtUtils("too-short", "oj-server", Duration.ofMinutes(30)));
    }
}
