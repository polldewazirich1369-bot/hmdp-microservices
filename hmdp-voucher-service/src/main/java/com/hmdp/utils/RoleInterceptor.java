package com.hmdp.utils;

import com.hmdp.annotation.RequireRole;
import com.hmdp.dto.UserDTO;
import com.hmdp.enums.UserRole;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Arrays;

@Component
public class RoleInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        HandlerMethod handlerMethod = (HandlerMethod) handler;
        RequireRole requireRole = handlerMethod.getMethodAnnotation(RequireRole.class);
        if (requireRole == null) {
            requireRole = handlerMethod.getBeanType().getAnnotation(RequireRole.class);
        }
        if (requireRole == null) {
            return true;
        }
        UserDTO user = UserHolder.getUser();
        if (user == null || user.getRole() == null) {
            response.setStatus(403);
            return false;
        }
        boolean allowed = Arrays.stream(requireRole.value())
                .anyMatch(role -> role.name().equals(user.getRole()));
        if (!allowed) {
            response.setStatus(403);
            return false;
        }
        return true;
    }
}
