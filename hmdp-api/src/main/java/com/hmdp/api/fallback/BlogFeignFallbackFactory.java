package com.hmdp.api.fallback;

import com.hmdp.api.client.BlogFeignClient;
import com.hmdp.dto.Result;
import feign.hystrix.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;

@Component
public class BlogFeignFallbackFactory implements FallbackFactory<BlogFeignClient> {
    @Override
    public BlogFeignClient create(Throwable cause) {
        return keyword -> Result.ok(Collections.emptyList());
    }
}
