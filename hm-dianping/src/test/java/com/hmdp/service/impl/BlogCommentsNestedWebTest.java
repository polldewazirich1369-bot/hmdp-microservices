package com.hmdp.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.test.context.ActiveProfiles("test")
class BlogCommentsNestedWebTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    void replyComment_nestedUnderParent() throws Exception {
        String phone = "13456789011";
        mockMvc.perform(post("/user/code").param("phone", phone)).andExpect(status().isOk());
        String code = stringRedisTemplate.opsForValue().get("login:code:" + phone);
        MvcResult login = mockMvc.perform(post("/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"phone\":\"%s\",\"code\":\"%s\"}", phone, code)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode loginData = objectMapper.readTree(login.getResponse().getContentAsString()).get("data");
        assertNotNull(loginData.get("accessToken"), "login should return accessToken");
        String token = loginData.get("accessToken").asText();

        String topBody = "{\"blogId\":4,\"content\":\"top comment\",\"parentId\":0}";
        MvcResult topResult = mockMvc.perform(post("/blog-comments")
                        .header("authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(topBody))
                .andExpect(status().isOk())
                .andReturn();
        long parentId = objectMapper.readTree(topResult.getResponse().getContentAsString()).get("data").asLong();

        String replyBody = String.format("{\"blogId\":4,\"content\":\"nested reply\",\"parentId\":%d}", parentId);
        mockMvc.perform(post("/blog-comments")
                        .header("authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(replyBody))
                .andExpect(status().isOk());

        MvcResult listResult = mockMvc.perform(get("/blog-comments/of/4"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode list = objectMapper.readTree(listResult.getResponse().getContentAsString()).get("data");
        assertTrue(list.isArray());
        boolean found = false;
        for (JsonNode item : list) {
            if (item.get("id").asLong() == parentId) {
                assertTrue(item.get("replies").size() >= 1);
                found = true;
            }
        }
        assertTrue(found, "parent comment should contain replies");
    }
}
