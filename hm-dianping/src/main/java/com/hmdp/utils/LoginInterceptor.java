package com.hmdp.utils;

import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

public class LoginInterceptor implements HandlerInterceptor {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (isPublicPath(request)) {
            return true;
        }
        if (UserHolder.getUser() == null) {
            response.setStatus(401);
            return false;
        }
        return true;
    }

    private boolean isPublicPath(HttpServletRequest request) {
        String method = request.getMethod();
        String uri = request.getRequestURI();
        if (isOpsPath(uri)) {
            return true;
        }
        if ("POST".equals(method) && PATH_MATCHER.match("/user/login", uri)) {
            return true;
        }
        if ("POST".equals(method) && PATH_MATCHER.match("/user/refresh", uri)) {
            return true;
        }
        if ("POST".equals(method) && PATH_MATCHER.match("/user/code", uri)) {
            return true;
        }
        if (!"GET".equals(method)) {
            return false;
        }
        return PATH_MATCHER.match("/shop/**", uri)
                || PATH_MATCHER.match("/voucher/**", uri)
                || PATH_MATCHER.match("/shop-type/**", uri)
                || PATH_MATCHER.match("/blog/hot", uri)
                || PATH_MATCHER.match("/blog/*", uri)
                || PATH_MATCHER.match("/blog/likes/**", uri)
                || PATH_MATCHER.match("/blog-comments/of/**", uri)
                || isPublicUserGet(uri);
    }

    private boolean isPublicUserGet(String uri) {
        if (PATH_MATCHER.match("/user/info/*", uri)) {
            return true;
        }
        if (uri.startsWith("/user/")) {
            String suffix = uri.substring("/user/".length());
            return suffix.matches("\\d+");
        }
        return false;
    }

    private boolean isOpsPath(String uri) {
        return PATH_MATCHER.match("/actuator/**", uri)
                || PATH_MATCHER.match("/doc.html", uri)
                || PATH_MATCHER.match("/swagger-resources/**", uri)
                || PATH_MATCHER.match("/v2/api-docs", uri)
                || PATH_MATCHER.match("/v3/api-docs/**", uri)
                || PATH_MATCHER.match("/webjars/**", uri);
    }
}
