package com.hmdp.controller;

import com.hmdp.entity.User;
import com.hmdp.service.IUserService;
import com.hmdp.utils.PasswordEncoder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.test.context.ActiveProfiles("test")
class PasswordLoginWebTest {

    private static final String PHONE = "13456789011";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private IUserService userService;

    @BeforeEach
    void seedPassword() {
        User user = userService.query().eq("phone", PHONE).one();
        if (user != null) {
            user.setPassword(PasswordEncoder.encodeForSeed("123456"));
            userService.updateById(user);
        }
    }

    @Test
    void passwordLoginShouldReturnTokens() throws Exception {
        String body = String.format("{\"phone\":\"%s\",\"password\":\"123456\"}", PHONE);
        mockMvc.perform(post("/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").exists())
                .andExpect(jsonPath("$.data.refreshToken").exists());
    }

    @Test
    void passwordLoginShouldRejectWrongPassword() throws Exception {
        String body = String.format("{\"phone\":\"%s\",\"password\":\"wrong\"}", PHONE);
        mockMvc.perform(post("/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false));
    }
}
