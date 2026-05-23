package com.hmdp.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MetricsConfig {

    @Bean
    public Counter seckillSuccessCounter(MeterRegistry registry) {
        return Counter.builder("hmdp.seckill.success")
                .description("秒杀成功次数")
                .register(registry);
    }

    @Bean
    public Counter seckillFailCounter(MeterRegistry registry) {
        return Counter.builder("hmdp.seckill.fail")
                .description("秒杀失败次数")
                .register(registry);
    }
}
