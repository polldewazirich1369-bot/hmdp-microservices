package com.hmdp.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserInfoUpdateWebTest {

    private static final String PHONE = "13456789011";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private String token;

    @BeforeEach
    void login() throws Exception {
        mockMvc.perform(post("/user/code").param("phone", PHONE)).andExpect(status().isOk());
        String code = stringRedisTemplate.opsForValue().get("login:code:" + PHONE);
        String body = String.format("{\"phone\":\"%s\",\"code\":\"%s\"}", PHONE, code);
        String resp = mockMvc.perform(post("/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        token = objectMapper.readTree(resp).get("data").get("accessToken").asText();
    }

    @Test
    void updateUserInfo() throws Exception {
        String dto = "{\"nickName\":\"测试昵称\",\"city\":\"杭州\",\"introduce\":\"hello\",\"gender\":false}";
        mockMvc.perform(put("/user/info")
                        .header("authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dto))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.city").value("杭州"));
    }
}
