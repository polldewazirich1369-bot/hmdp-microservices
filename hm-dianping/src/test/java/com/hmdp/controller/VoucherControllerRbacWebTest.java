package com.hmdp.controller;

import com.hmdp.dto.UserDTO;
import com.hmdp.service.IVoucherService;
import com.hmdp.utils.LoginInterceptor;
import com.hmdp.utils.RoleInterceptor;
import com.hmdp.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class VoucherControllerRbacWebTest {

    @Mock
    private IVoucherService voucherService;

    @InjectMocks
    private VoucherController voucherController;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(voucherController)
                .addInterceptors(new LoginInterceptor(), new RoleInterceptor())
                .build();
    }

    @AfterEach
    void tearDown() {
        UserHolder.removeUser();
    }

    @Test
    void addSeckillVoucher_withoutLogin_returns401() throws Exception {
        mockMvc.perform(post("/voucher/seckill")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void addSeckillVoucher_asUser_returns403() throws Exception {
        saveUser("USER");
        mockMvc.perform(post("/voucher/seckill")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void addSeckillVoucher_asMerchant_returns200() throws Exception {
        saveUser("MERCHANT");
        doNothing().when(voucherService).addSeckillVoucher(any());

        mockMvc.perform(post("/voucher/seckill")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
    }

    private void saveUser(String role) {
        UserDTO user = new UserDTO();
        user.setId(1L);
        user.setRole(role);
        UserHolder.saveUser(user);
    }
}
