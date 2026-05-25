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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SignWebTest {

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
        mockMvc.perform(post("/user/code").param("phone", PHONE));
        String code = stringRedisTemplate.opsForValue().get("login:code:" + PHONE);
        String body = String.format("{\"phone\":\"%s\",\"code\":\"%s\"}", PHONE, code);
        String resp = mockMvc.perform(post("/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn().getResponse().getContentAsString();
        token = objectMapper.readTree(resp).get("data").get("accessToken").asText();
    }

    @Test
    void signAndCount() throws Exception {
        mockMvc.perform(post("/user/sign").header("authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/user/sign/count").header("authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.signedToday").value(true));
    }
}
