package com.hmdp.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Data
@Component
@ConfigurationProperties(prefix = "hmdp.bloom")
public class BloomFilterProperties {

    private boolean failOpen = true;
    private String rebuildCron = "0 0 3 * * ?";
    private Map<String, DomainConfig> domains = new HashMap<>();

    @Data
    public static class DomainConfig {
        private boolean enabled = true;
        private String redisKey;
        private long expectedInsertions = 10000;
        private double falsePositiveProbability = 0.01;
    }
}
