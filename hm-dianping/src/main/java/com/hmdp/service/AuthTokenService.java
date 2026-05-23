package com.hmdp.service;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.lang.UUID;
import com.hmdp.config.JwtProperties;
import com.hmdp.dto.LoginTokenVO;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.utils.JwtUtil;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;

@Service
public class AuthTokenService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private JwtUtil jwtUtil;
    @Resource
    private JwtProperties jwtProperties;

    public LoginTokenVO issueTokenPair(User user) {
        String accessJti = UUID.randomUUID().toString(true);
        String refreshToken = UUID.randomUUID().toString(true);

        UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fieldName, fieldValue) -> fieldValue.toString()));
        userMap.put("refreshToken", refreshToken);

        String tokenKey = LOGIN_USER_KEY + accessJti;
        stringRedisTemplate.opsForHash().putAll(tokenKey, userMap);
        stringRedisTemplate.expire(tokenKey, jwtProperties.getAccessTtlMinutes(), TimeUnit.MINUTES);

        Map<String, String> refreshMap = new HashMap<>();
        refreshMap.put("userId", user.getId().toString());
        refreshMap.put("accessJti", accessJti);
        String refreshKey = LOGIN_REFRESH_KEY + refreshToken;
        stringRedisTemplate.opsForHash().putAll(refreshKey, refreshMap);
        stringRedisTemplate.expire(refreshKey, jwtProperties.getRefreshTtlDays(), TimeUnit.DAYS);

        LoginTokenVO vo = new LoginTokenVO();
        vo.setAccessToken(jwtUtil.createAccessToken(accessJti, user.getId()));
        vo.setRefreshToken(refreshToken);
        vo.setExpiresIn(jwtProperties.getAccessTtlMinutes() * 60);
        return vo;
    }

    public void revokeByAccessJti(String accessJti, Map<Object, Object> session) {
        if (accessJti != null) {
            stringRedisTemplate.delete(LOGIN_USER_KEY + accessJti);
        }
        if (session != null) {
            Object refreshToken = session.get("refreshToken");
            if (refreshToken != null) {
                stringRedisTemplate.delete(LOGIN_REFRESH_KEY + refreshToken.toString());
            }
        }
    }

    public void revokeRefreshToken(String refreshToken) {
        if (refreshToken == null) {
            return;
        }
        String refreshKey = LOGIN_REFRESH_KEY + refreshToken;
        Map<Object, Object> refreshMap = stringRedisTemplate.opsForHash().entries(refreshKey);
        if (!refreshMap.isEmpty()) {
            Object accessJti = refreshMap.get("accessJti");
            if (accessJti != null) {
                stringRedisTemplate.delete(LOGIN_USER_KEY + accessJti.toString());
            }
        }
        stringRedisTemplate.delete(refreshKey);
    }
}
