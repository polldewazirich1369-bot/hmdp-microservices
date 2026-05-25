package com.hmdp.lock.config;

import com.hmdp.lock.LockProperties;
import com.hmdp.lock.RedissonConfigHelper;
import com.hmdp.lock.aspect.DistributedLockAspect;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration
@ConditionalOnClass(RedissonClient.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(LockProperties.class)
@Import(DistributedLockAspect.class)
public class HmdpLockAutoConfiguration {

    @Bean(destroyMethod = "shutdown")
    @ConditionalOnMissingBean(RedissonClient.class)
    public RedissonClient redissonClient(
            @Value("${spring.redis.host:127.0.0.1}") String host,
            @Value("${spring.redis.port:6379}") int port,
            @Value("${spring.redis.password:}") String password) {
        return Redisson.create(RedissonConfigHelper.singleServerConfig(
                "redis://" + host + ":" + port, emptyToNull(password)));
    }

    private static String emptyToNull(String password) {
        return password == null || password.isEmpty() ? null : password;
    }
}
