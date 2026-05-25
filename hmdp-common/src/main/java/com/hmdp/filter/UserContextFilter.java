package com.hmdp.filter;

import com.hmdp.constant.GatewayHeaders;
import com.hmdp.dto.UserDTO;
import com.hmdp.utils.UserHolder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * 微服务侧从 Gateway 透传的 Header 恢复 UserHolder。
 */
@Component
@Order(0)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class UserContextFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            String userId = request.getHeader(GatewayHeaders.USER_ID);
            if (userId != null && !userId.isEmpty()) {
                UserDTO user = new UserDTO();
                user.setId(Long.valueOf(userId));
                user.setRole(request.getHeader(GatewayHeaders.USER_ROLE));
                user.setNickName(request.getHeader(GatewayHeaders.USER_NICK));
                user.setIcon(request.getHeader(GatewayHeaders.USER_ICON));
                UserHolder.saveUser(user);
            }
            filterChain.doFilter(request, response);
        } finally {
            UserHolder.removeUser();
        }
    }
}
