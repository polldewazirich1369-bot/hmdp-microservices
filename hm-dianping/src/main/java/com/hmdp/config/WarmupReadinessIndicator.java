package com.hmdp.config;

import com.hmdp.lock.DistributedLockTemplate;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

import static com.hmdp.utils.RedisConstants.WARMUP_LATCH_KEY;

@Component("warmupReadiness")
@Profile("!test")
public class WarmupReadinessIndicator implements HealthIndicator {

    @Resource
    private DistributedLockTemplate lockTemplate;

    @Override
    public Health health() {
        long remaining = lockTemplate.getCountDownLatchCount(WARMUP_LATCH_KEY);
        if (remaining <= 0) {
            return Health.up().withDetail("warmup", "completed").build();
        }
        return Health.down().withDetail("warmupRemaining", remaining).build();
    }
}
