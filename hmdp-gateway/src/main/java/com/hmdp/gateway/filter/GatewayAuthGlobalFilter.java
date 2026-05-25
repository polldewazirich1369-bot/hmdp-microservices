package com.hmdp.gateway.filter;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.hmdp.config.JwtProperties;
import com.hmdp.constant.GatewayHeaders;
import com.hmdp.dto.UserDTO;
import com.hmdp.utils.JwtUtil;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.annotation.Resource;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.LOGIN_USER_KEY;

@Component
public class GatewayAuthGlobalFilter implements GlobalFilter, Ordered {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private JwtUtil jwtUtil;
    @Resource
    private JwtProperties jwtProperties;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();
        String method = request.getMethodValue();

        if (GatewayPublicPathMatcher.isPublic(method, path)) {
            return chain.filter(exchange);
        }

        String token = request.getHeaders().getFirst("authorization");
        if (StrUtil.isBlank(token)) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }

        String jti = jwtUtil.getJti(token);
        if (StrUtil.isBlank(jti)) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }

        String key = LOGIN_USER_KEY + jti;
        Map<Object, Object> userMap = stringRedisTemplate.opsForHash().entries(key);
        if (userMap.isEmpty()) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }

        UserDTO user = BeanUtil.fillBeanWithMap(userMap, new UserDTO(), false);
        stringRedisTemplate.expire(key, jwtProperties.getAccessTtlMinutes(), TimeUnit.MINUTES);

        ServerHttpRequest mutated = request.mutate()
                .header(GatewayHeaders.USER_ID, String.valueOf(user.getId()))
                .header(GatewayHeaders.USER_ROLE, user.getRole() == null ? "" : user.getRole())
                .header(GatewayHeaders.USER_NICK, user.getNickName() == null ? "" : user.getNickName())
                .header(GatewayHeaders.USER_ICON, user.getIcon() == null ? "" : user.getIcon())
                .build();
        return chain.filter(exchange.mutate().request(mutated).build());
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
