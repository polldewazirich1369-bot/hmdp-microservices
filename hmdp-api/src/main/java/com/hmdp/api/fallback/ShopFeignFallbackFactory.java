package com.hmdp.api.fallback;

import com.hmdp.api.client.ShopFeignClient;
import com.hmdp.dto.Result;
import feign.hystrix.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;

@Component
public class ShopFeignFallbackFactory implements FallbackFactory<ShopFeignClient> {
    @Override
    public ShopFeignClient create(Throwable cause) {
        return keyword -> Result.ok(Collections.emptyList());
    }
}
