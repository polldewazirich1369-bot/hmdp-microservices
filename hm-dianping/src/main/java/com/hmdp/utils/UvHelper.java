package com.hmdp.utils;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import static com.hmdp.utils.RedisConstants.*;

@Component
public class UvHelper {

    private final StringRedisTemplate stringRedisTemplate;

    public UvHelper(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public void recordShopUv(Long shopId, String visitorKey) {
        if (shopId == null || visitorKey == null) {
            return;
        }
        stringRedisTemplate.opsForHyperLogLog().add(SHOP_UV_KEY + shopId, visitorKey);
    }

    public void recordBlogUv(Long blogId, String visitorKey) {
        if (blogId == null || visitorKey == null) {
            return;
        }
        stringRedisTemplate.opsForHyperLogLog().add(BLOG_UV_KEY + blogId, visitorKey);
    }

    public long countShopUv(Long shopId) {
        Long count = stringRedisTemplate.opsForHyperLogLog().size(SHOP_UV_KEY + shopId);
        return count == null ? 0L : count;
    }

    public long countBlogUv(Long blogId) {
        Long count = stringRedisTemplate.opsForHyperLogLog().size(BLOG_UV_KEY + blogId);
        return count == null ? 0L : count;
    }
}
