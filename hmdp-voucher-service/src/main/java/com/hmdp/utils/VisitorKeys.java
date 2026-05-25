package com.hmdp.utils;

import com.hmdp.dto.UserDTO;

import javax.servlet.http.HttpServletRequest;

public final class VisitorKeys {

    private VisitorKeys() {
    }

    public static String resolve(HttpServletRequest request) {
        UserDTO user = UserHolder.getUser();
        if (user != null) {
            return "u:" + user.getId();
        }
        if (request != null) {
            return "ip:" + request.getRemoteAddr();
        }
        return null;
    }
}
