package com.hmdp.dto;

import lombok.Data;

@Data
public class LoginTokenVO {
    private String accessToken;
    private String refreshToken;
    /** Access Token 有效期（秒） */
    private long expiresIn;
}
