package com.hmdp;

import com.hmdp.config.JwtProperties;
import com.hmdp.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("test-secret-key");
        properties.setAccessTtlMinutes(30);
        jwtUtil = new JwtUtil(properties);
    }

    @Test
    void createAndParseAccessToken() {
        String jti = "abc123";
        Long userId = 42L;

        String token = jwtUtil.createAccessToken(jti, userId);
        assertNotNull(token);
        assertTrue(token.split("\\.").length >= 3);

        Claims claims = jwtUtil.parseToken(token);
        assertNotNull(claims);
        assertEquals(jti, claims.getId());
        assertEquals(userId, claims.get("userId", Long.class));
        assertEquals(jti, jwtUtil.getJti(token));
    }

    @Test
    void parseTamperedTokenReturnsNull() {
        String token = jwtUtil.createAccessToken("jti1", 1L);
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertNull(jwtUtil.parseToken(tampered));
        assertNull(jwtUtil.getJti(tampered));
    }
}
