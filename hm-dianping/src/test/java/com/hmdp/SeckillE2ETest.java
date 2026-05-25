package com.hmdp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.service.IVoucherOrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static com.hmdp.utils.RedisConstants.SECKILL_STOCK_KEY;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 秒杀全链路：创建券 → Lua 扣库存 → Stream 异步 → 订单入库
 * 依赖本地 MySQL + Redis 在线。
 */
@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.test.context.ActiveProfiles("test")
class SeckillE2ETest {

    private static final String MERCHANT_PHONE = "13838411438";
    private static final String USER_PHONE = "13456789011";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private IVoucherOrderService voucherOrderService;

    @Test
    void seckillPipeline_createsOrderInDatabase() throws Exception {
        String merchantToken = login(MERCHANT_PHONE);
        Long voucherId = createSeckillVoucher(merchantToken);

        String stock = stringRedisTemplate.opsForValue().get(SECKILL_STOCK_KEY + voucherId);
        assertNotNull(stock, "Redis 秒杀库存应已预热");
        assertTrue(Integer.parseInt(stock) > 0);
        // 重建 MySQL 后 voucherId 可能复用，需清掉 Redis 中旧的下单标记
        stringRedisTemplate.delete("seckill:order:" + voucherId);

        String userToken = login(USER_PHONE);
        MvcResult seckillResult = mockMvc.perform(post("/voucher-order/seckill/{id}", voucherId)
                        .header("authorization", userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        JsonNode root = objectMapper.readTree(seckillResult.getResponse().getContentAsString());
        long orderId = root.get("data").asLong();

        VoucherOrder order = waitForOrder(orderId, 15_000);
        assertNotNull(order, "Stream 消费后订单应写入数据库");
        assertEquals(4L, order.getUserId());
        assertEquals(voucherId, order.getVoucherId());
    }

    private Long createSeckillVoucher(String token) throws Exception {
        LocalDateTime now = LocalDateTime.now();
        String begin = now.minusDays(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
        String end = now.plusDays(30).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
        String body = String.format(
                "{\"shopId\":1,\"title\":\"E2E秒杀券\",\"subTitle\":\"test\",\"payValue\":100,\"actualValue\":200," +
                        "\"stock\":50,\"beginTime\":\"%s\",\"endTime\":\"%s\"}", begin, end);

        MvcResult result = mockMvc.perform(post("/voucher/seckill")
                        .header("authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.get("data").asLong();
    }

    private String login(String phone) throws Exception {
        mockMvc.perform(post("/user/code").param("phone", phone)).andExpect(status().isOk());
        String code = stringRedisTemplate.opsForValue().get("login:code:" + phone);
        assertNotNull(code, "验证码应写入 Redis");

        String body = String.format("{\"phone\":\"%s\",\"code\":\"%s\"}", phone, code);
        MvcResult result = mockMvc.perform(post("/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode data = root.get("data");
        if (data.has("accessToken")) {
            return data.get("accessToken").asText();
        }
        return data.asText();
    }

    private VoucherOrder waitForOrder(long orderId, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            VoucherOrder order = voucherOrderService.getById(orderId);
            if (order != null) {
                return order;
            }
            Thread.sleep(500);
        }
        return voucherOrderService.getById(orderId);
    }
}
