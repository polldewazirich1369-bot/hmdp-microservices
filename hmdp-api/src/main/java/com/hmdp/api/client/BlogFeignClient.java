package com.hmdp.api.client;

import com.hmdp.api.fallback.BlogFeignFallbackFactory;
import com.hmdp.dto.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

@FeignClient(name = "hmdp-social-service", contextId = "blogFeignClient", fallbackFactory = BlogFeignFallbackFactory.class)
public interface BlogFeignClient {

    @GetMapping("/internal/blog/search")
    Result searchByKeyword(@RequestParam("keyword") String keyword);
}
