package com.hmdp.utils;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;

@Component
public class RateLimitHelper {

    private final StringRedisTemplate stringRedisTemplate;

    @Value("${hmdp.ratelimit.disabled:false}")
    private boolean rateLimitDisabled;

    public RateLimitHelper(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 滑动窗口限流
     * @return true 允许通过，false 被限流
     */
    public boolean tryAcquire(String key, int maxCount, long windowSeconds) {
        if (rateLimitDisabled) {
            return true;
        }
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count == null) {
            return true;
        }
        if (count == 1) {
            stringRedisTemplate.expire(key, windowSeconds, TimeUnit.SECONDS);
        }
        return count <= maxCount;
    }

    /**
     * 固定间隔限流（如验证码 60s 一次）
     */
    public boolean tryAcquireOnce(String key, long intervalSeconds) {
        if (rateLimitDisabled) {
            return true;
        }
        Boolean ok = stringRedisTemplate.opsForValue()
                .setIfAbsent(key, "1", intervalSeconds, TimeUnit.SECONDS);
        return Boolean.TRUE.equals(ok);
    }

    public boolean tryAcquireSmsCode(String phone, String clientIp) {
        if (!tryAcquireOnce(LIMIT_CODE_PHONE_KEY + phone, LIMIT_CODE_PHONE_SECONDS)) {
            return false;
        }
        return tryAcquire(LIMIT_CODE_IP_KEY + clientIp, LIMIT_CODE_IP_MAX, LIMIT_CODE_IP_WINDOW_SECONDS);
    }
}
