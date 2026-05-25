package com.hmdp.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmdp.service.IVoucherOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class VoucherClaimWebTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private IVoucherOrderService voucherOrderService;

    private String token;
    private Long userId;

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
        JsonNode data = objectMapper.readTree(resp).get("data");
        token = data.get("accessToken").asText();
        userId = data.has("userId") ? data.get("userId").asLong() : 4L;
        voucherOrderService.remove(voucherOrderService.query()
                .eq("user_id", userId)
                .eq("voucher_id", 1L)
                .getWrapper());
    }

    @Test
    void claimNormalVoucher() throws Exception {
        mockMvc.perform(post("/voucher/1/claim").header("authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
}
