package com.hmdp.config;

import com.hmdp.service.IVoucherOrderService;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.entity.VoucherOrder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.List;

import static com.hmdp.utils.RedisConstants.SECKILL_STOCK_KEY;

@Slf4j
@Component
public class OrderExpireScheduler {

    @Resource
    private IVoucherOrderService voucherOrderService;
    @Resource
    private ISeckillVoucherService seckillVoucherService;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Scheduled(fixedDelay = 60000)
    public void cancelExpiredUnpaidOrders() {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(15);
        List<VoucherOrder> expired = voucherOrderService.query()
                .eq("status", 1)
                .lt("create_time", deadline)
                .last("LIMIT 100")
                .list();
        for (VoucherOrder order : expired) {
            order.setStatus(4);
            order.setUpdateTime(LocalDateTime.now());
            voucherOrderService.updateById(order);
            seckillVoucherService.update()
                    .setSql("stock = stock + 1")
                    .eq("voucher_id", order.getVoucherId())
                    .update();
            stringRedisTemplate.opsForValue().increment(SECKILL_STOCK_KEY + order.getVoucherId());
            log.info("未支付订单已取消并释放库存: {}", order.getId());
        }
    }
}
