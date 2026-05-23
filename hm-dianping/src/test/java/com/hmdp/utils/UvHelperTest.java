package com.hmdp.utils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HyperLogLogOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import static com.hmdp.utils.RedisConstants.SHOP_UV_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UvHelperTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private HyperLogLogOperations<String, String> hyperLogLogOperations;

    private UvHelper uvHelper;

    @BeforeEach
    void setUp() {
        when(stringRedisTemplate.opsForHyperLogLog()).thenReturn(hyperLogLogOperations);
        uvHelper = new UvHelper(stringRedisTemplate);
    }

    @Test
    void recordShopUv_addsVisitorToHyperLogLog() {
        uvHelper.recordShopUv(1L, "u:4");
        verify(hyperLogLogOperations).add(SHOP_UV_KEY + 1, "u:4");
    }

    @Test
    void countShopUv_returnsSize() {
        when(hyperLogLogOperations.size(SHOP_UV_KEY + 2)).thenReturn(128L);
        assertEquals(128L, uvHelper.countShopUv(2L));
    }
}
