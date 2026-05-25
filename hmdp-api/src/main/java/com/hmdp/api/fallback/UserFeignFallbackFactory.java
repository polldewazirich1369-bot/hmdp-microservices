package com.hmdp.api.fallback;

import com.hmdp.api.client.UserFeignClient;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import feign.hystrix.FallbackFactory;
import org.springframework.stereotype.Component;

@Component
public class UserFeignFallbackFactory implements FallbackFactory<UserFeignClient> {
    @Override
    public UserFeignClient create(Throwable cause) {
        return id -> {
            UserDTO dto = new UserDTO();
            dto.setId(id);
            dto.setNickName("用户已注销");
            dto.setIcon("");
            return Result.ok(dto);
        };
    }
}
