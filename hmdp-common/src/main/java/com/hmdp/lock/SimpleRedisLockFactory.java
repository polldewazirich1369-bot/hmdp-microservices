package com.hmdp.lock;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Component
public class SimpleRedisLockFactory {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    public SimpleRedisLock getLock(String lockName) {
        return new SimpleRedisLock(stringRedisTemplate, lockName);
    }
}
