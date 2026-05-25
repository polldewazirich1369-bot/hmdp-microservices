package com.hmdp.utils;

import com.hmdp.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Date;

@Slf4j
@Component
public class JwtUtil {

    private final JwtProperties jwtProperties;

    public JwtUtil(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
    }

    public String createAccessToken(String jti, Long userId) {
        return Jwts.builder()
                .setId(jti)
                .claim("userId", userId)
                .claim("type", "access")
                .signWith(SignatureAlgorithm.HS256, jwtProperties.getSecret())
                .setExpiration(new Date(System.currentTimeMillis()
                        + jwtProperties.getAccessTtlMinutes() * 60 * 1000))
                .compact();
    }

    /** @deprecated 使用 {@link #createAccessToken} */
    @Deprecated
    public String createToken(String jti, Long userId) {
        return createAccessToken(jti, userId);
    }

    public Claims parseToken(String token) {
        try {
            return Jwts.parser()
                    .setSigningKey(jwtProperties.getSecret())
                    .parseClaimsJws(token)
                    .getBody();
        } catch (Exception e) {
            log.debug("JWT parse failed: {}", e.getMessage());
            return null;
        }
    }

    public String getJti(String token) {
        Claims claims = parseToken(token);
        if (claims == null) {
            return null;
        }
        return claims.getId();
    }
}
