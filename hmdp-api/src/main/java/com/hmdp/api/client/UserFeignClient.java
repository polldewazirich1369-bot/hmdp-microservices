package com.hmdp.api.client;

import com.hmdp.api.fallback.UserFeignFallbackFactory;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "hmdp-user-service", contextId = "userFeignClient", fallbackFactory = UserFeignFallbackFactory.class)
public interface UserFeignClient {

    @GetMapping("/internal/user/{id}")
    Result getUserById(@PathVariable("id") Long id);
}
