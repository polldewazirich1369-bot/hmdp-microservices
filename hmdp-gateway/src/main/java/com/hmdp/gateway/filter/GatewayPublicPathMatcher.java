package com.hmdp.gateway.filter;

import org.springframework.util.AntPathMatcher;

public final class GatewayPublicPathMatcher {

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private GatewayPublicPathMatcher() {
    }

    public static boolean isPublic(String method, String uri) {
        if (isOpsPath(uri) || MATCHER.match("/search/**", uri)) {
            return true;
        }
        if ("POST".equals(method) && MATCHER.match("/user/login", uri)) {
            return true;
        }
        if ("POST".equals(method) && MATCHER.match("/user/refresh", uri)) {
            return true;
        }
        if ("POST".equals(method) && MATCHER.match("/user/code", uri)) {
            return true;
        }
        if (!"GET".equals(method)) {
            return uri.startsWith("/internal/");
        }
        return MATCHER.match("/shop/**", uri)
                || MATCHER.match("/voucher/**", uri)
                || MATCHER.match("/shop-type/**", uri)
                || MATCHER.match("/blog/hot", uri)
                || MATCHER.match("/blog/*", uri)
                || MATCHER.match("/blog/likes/**", uri)
                || MATCHER.match("/blog-comments/of/**", uri)
                || isPublicUserGet(uri);
    }

    private static boolean isPublicUserGet(String uri) {
        if (MATCHER.match("/user/info/*", uri)) {
            return true;
        }
        if (uri.startsWith("/user/")) {
            String suffix = uri.substring("/user/".length());
            return suffix.matches("\\d+");
        }
        return false;
    }

    private static boolean isOpsPath(String uri) {
        return MATCHER.match("/actuator/**", uri)
                || MATCHER.match("/doc.html", uri)
                || MATCHER.match("/swagger-resources/**", uri)
                || MATCHER.match("/v2/api-docs", uri)
                || MATCHER.match("/v3/api-docs/**", uri)
                || MATCHER.match("/webjars/**", uri);
    }
}
