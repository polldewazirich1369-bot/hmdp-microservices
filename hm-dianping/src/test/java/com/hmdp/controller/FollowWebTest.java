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
class FollowWebTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private String token;

    @BeforeEach
    void login() throws Exception {
        String phone = "13456789011";
        mockMvc.perform(post("/user/code").param("phone", phone));
        String code = stringRedisTemplate.opsForValue().get("login:code:" + phone);
        String body = String.format("{\"phone\":\"%s\",\"code\":\"%s\"}", phone, code);
        String resp = mockMvc.perform(post("/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn().getResponse().getContentAsString();
        token = objectMapper.readTree(resp).get("data").get("accessToken").asText();
    }

    @Test
    void followAndUnfollow() throws Exception {
        Long targetId = 2L;
        mockMvc.perform(put("/follow/" + targetId + "/true")
                        .header("authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/follow/or/not/" + targetId)
                        .header("authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));

        mockMvc.perform(put("/follow/" + targetId + "/false")
                        .header("authorization", token))
                .andExpect(status().isOk());
    }
}
