package com.hmdp.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BlogBloomWebTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void fakeBlogIdShouldBeRejectedByBloom() throws Exception {
        mockMvc.perform(get("/blog/999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("笔记不存在！"));
    }

    @Test
    void existingBlogShouldBeAccessible() throws Exception {
        mockMvc.perform(get("/blog/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
}
