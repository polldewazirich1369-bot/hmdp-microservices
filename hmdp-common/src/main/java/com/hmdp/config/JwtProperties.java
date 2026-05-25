package com.hmdp.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {

    private String secret;
    /** Access Token 有效期（分钟），默认 15 */
    private long accessTtlMinutes = 15;
    /** Refresh Token 有效期（天），默认 7 */
    private long refreshTtlDays = 7;

    /** @deprecated 使用 accessTtlMinutes */
    @Deprecated
    private long ttlMinutes = 15;

    public long getAccessTtlMinutes() {
        return accessTtlMinutes > 0 ? accessTtlMinutes : ttlMinutes;
    }
}
