package com.hmdp.bloom;

import com.hmdp.config.BloomFilterProperties;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("bloomFilterHealth")
@RequiredArgsConstructor
public class BloomFilterHealthIndicator implements HealthIndicator {

    private final BloomFilterProperties properties;
    private final RedissonClient redissonClient;

    @Override
    public Health health() {
        Health.Builder builder = Health.up();
        if (properties.getDomains() == null) {
            return builder.withDetail("message", "no bloom domains configured").build();
        }
        boolean allOk = true;
        for (BloomFilterDomain domain : BloomFilterDomain.values()) {
            BloomFilterProperties.DomainConfig config = properties.getDomains().get(domain.getConfigKey());
            if (config == null || !config.isEnabled()) {
                builder.withDetail(domain.getConfigKey(), "disabled");
                continue;
            }
            RBloomFilter<Long> filter = redissonClient.getBloomFilter(config.getRedisKey());
            boolean exists = filter.isExists();
            long count = exists ? filter.count() : 0;
            builder.withDetail(domain.getConfigKey() + ".initialized", exists);
            builder.withDetail(domain.getConfigKey() + ".estimatedSize", count);
            if (!exists) {
                allOk = false;
            }
        }
        return allOk ? builder.build() : builder.down().withDetail("reason", "one or more bloom filters not initialized").build();
    }
}
