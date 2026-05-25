package com.hmdp.lock;

import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.BooleanUtil;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.Collections;
import java.util.concurrent.TimeUnit;

/**
 * SETNX + Lua 原子释放，适用于轻量互斥场景（如缓存重建）。
 */
public class SimpleRedisLock implements ILock {

    private static final String KEY_PREFIX = "lock:";
    private static final String ID_PREFIX = UUID.randomUUID().toString(true) + "-";
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT;

    static {
        UNLOCK_SCRIPT = new DefaultRedisScript<>();
        UNLOCK_SCRIPT.setLocation(new ClassPathResource("lock/unlock.lua"));
        UNLOCK_SCRIPT.setResultType(Long.class);
    }

    private final StringRedisTemplate stringRedisTemplate;
    private final String lockName;

    public SimpleRedisLock(StringRedisTemplate stringRedisTemplate, String lockName) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.lockName = lockName;
    }

    private String threadToken() {
        return ID_PREFIX + Thread.currentThread().getId();
    }

    private String redisKey() {
        return KEY_PREFIX + lockName;
    }

    @Override
    public boolean tryLock(long timeoutSec) {
        Boolean acquired = stringRedisTemplate.opsForValue()
                .setIfAbsent(redisKey(), threadToken(), timeoutSec, TimeUnit.SECONDS);
        return BooleanUtil.isTrue(acquired);
    }

    @Override
    public void unlock() {
        stringRedisTemplate.execute(UNLOCK_SCRIPT, Collections.singletonList(redisKey()), threadToken());
    }
}
