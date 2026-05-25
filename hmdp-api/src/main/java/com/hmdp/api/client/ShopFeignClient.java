package com.hmdp.api.client;

import com.hmdp.api.fallback.ShopFeignFallbackFactory;
import com.hmdp.dto.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

@FeignClient(name = "hmdp-shop-service", contextId = "shopFeignClient", fallbackFactory = ShopFeignFallbackFactory.class)
public interface ShopFeignClient {

    @GetMapping("/internal/shop/search")
    Result searchByName(@RequestParam("keyword") String keyword);
}
