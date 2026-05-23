package com.hmdp.utils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimitHelperTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private RateLimitHelper rateLimitHelper;

    @BeforeEach
    void setUp() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        rateLimitHelper = new RateLimitHelper(stringRedisTemplate);
    }

    @Test
    void tryAcquire_allowsWithinWindow() {
        when(valueOperations.increment("limit:test")).thenReturn(1L, 2L, 3L);

        assertTrue(rateLimitHelper.tryAcquire("limit:test", 3, 60));
        assertTrue(rateLimitHelper.tryAcquire("limit:test", 3, 60));
        assertTrue(rateLimitHelper.tryAcquire("limit:test", 3, 60));

        verify(stringRedisTemplate).expire("limit:test", 60, TimeUnit.SECONDS);
    }

    @Test
    void tryAcquire_blocksWhenExceedsMax() {
        when(valueOperations.increment("limit:test")).thenReturn(11L);

        assertFalse(rateLimitHelper.tryAcquire("limit:test", 10, 60));
    }

    @Test
    void tryAcquireOnce_blocksRepeatWithinInterval() {
        when(valueOperations.setIfAbsent(eq("limit:once"), eq("1"), eq(60L), eq(TimeUnit.SECONDS)))
                .thenReturn(true, false);

        assertTrue(rateLimitHelper.tryAcquireOnce("limit:once", 60));
        assertFalse(rateLimitHelper.tryAcquireOnce("limit:once", 60));
    }

    @Test
    void tryAcquireSmsCode_blocksWhenPhoneLimited() {
        when(valueOperations.setIfAbsent(
                eq(LIMIT_CODE_PHONE_KEY + "13800138000"), eq("1"), eq(LIMIT_CODE_PHONE_SECONDS), eq(TimeUnit.SECONDS)))
                .thenReturn(false);

        assertFalse(rateLimitHelper.tryAcquireSmsCode("13800138000", "127.0.0.1"));
        verify(valueOperations, never()).increment(anyString());
    }

    @Test
    void tryAcquireSmsCode_blocksWhenIpLimited() {
        when(valueOperations.setIfAbsent(
                eq(LIMIT_CODE_PHONE_KEY + "13800138000"), eq("1"), eq(LIMIT_CODE_PHONE_SECONDS), eq(TimeUnit.SECONDS)))
                .thenReturn(true);
        when(valueOperations.increment(LIMIT_CODE_IP_KEY + "127.0.0.1")).thenReturn(11L);

        assertFalse(rateLimitHelper.tryAcquireSmsCode("13800138000", "127.0.0.1"));
    }
}
