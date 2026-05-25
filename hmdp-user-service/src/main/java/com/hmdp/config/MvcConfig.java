package com.hmdp.config;

import com.hmdp.utils.RoleInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.annotation.Resource;

@Configuration
public class MvcConfig implements WebMvcConfigurer {

    @Resource
    private RoleInterceptor roleInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // JWT 鉴权已收敛到 Gateway；本服务仅保留 RBAC
        registry.addInterceptor(roleInterceptor).addPathPatterns("/**").order(0);
    }
}
