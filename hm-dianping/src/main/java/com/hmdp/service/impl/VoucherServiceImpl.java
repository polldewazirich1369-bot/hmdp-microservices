package com.hmdp.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.bloom.BloomFilterDomain;
import com.hmdp.bloom.BloomFilterManager;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Voucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherMapper;
import com.hmdp.entity.SeckillVoucher;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.service.IVoucherService;
import com.hmdp.utils.RedisIdWorker;
import com.hmdp.utils.UserHolder;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static com.hmdp.utils.RedisConstants.SECKILL_STOCK_KEY;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class VoucherServiceImpl extends ServiceImpl<VoucherMapper, Voucher> implements IVoucherService {

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private RedisIdWorker redisIdWorker;

    @Resource
    private BloomFilterManager bloomFilterManager;

    @Override
    public boolean save(Voucher entity) {
        boolean ok = super.save(entity);
        if (ok && entity.getId() != null) {
            bloomFilterManager.add(BloomFilterDomain.VOUCHER, entity.getId());
        }
        return ok;
    }

    @Override
    public Result queryVoucherOfShop(Long shopId) {
        // 查询优惠券信息
        List<Voucher> vouchers = getBaseMapper().queryVoucherOfShop(shopId);
        // 返回结果
        return Result.ok(vouchers);
    }

    @Override
    @Transactional
    public void addSeckillVoucher(Voucher voucher) {
        // 保存优惠券
        save(voucher);
        // 保存秒杀信息
        SeckillVoucher seckillVoucher = new SeckillVoucher();
        seckillVoucher.setVoucherId(voucher.getId());
        seckillVoucher.setStock(voucher.getStock());
        seckillVoucher.setBeginTime(voucher.getBeginTime());
        seckillVoucher.setEndTime(voucher.getEndTime());
        seckillVoucherService.save(seckillVoucher);
        // 预热秒杀库存到 Redis，供 Lua 脚本扣减
        String stockKey = SECKILL_STOCK_KEY + voucher.getId();
        stringRedisTemplate.opsForValue().set(stockKey, voucher.getStock().toString());
        LocalDateTime endTime = voucher.getEndTime();
        if (endTime != null && endTime.isAfter(LocalDateTime.now())) {
            stringRedisTemplate.expire(stockKey, Duration.between(LocalDateTime.now(), endTime));
        }
    }

    @Override
    public Result claimVoucher(Long voucherId) {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }
        if (!bloomFilterManager.mightContain(BloomFilterDomain.VOUCHER, voucherId)) {
            return Result.fail("优惠券不可用");
        }
        Voucher voucher = getById(voucherId);
        if (voucher == null || voucher.getStatus() != 1) {
            return Result.fail("优惠券不可用");
        }
        if (voucher.getType() != null && voucher.getType() == 1) {
            return Result.fail("秒杀券请使用抢购入口");
        }
        int count = voucherOrderService.query()
                .eq("user_id", user.getId())
                .eq("voucher_id", voucherId)
                .count();
        if (count > 0) {
            return Result.fail("您已领取过该券");
        }
        VoucherOrder order = new VoucherOrder();
        order.setId(redisIdWorker.nextId("order"));
        order.setUserId(user.getId());
        order.setVoucherId(voucherId);
        order.setPayType(1);
        order.setStatus(2);
        order.setCreateTime(LocalDateTime.now());
        order.setPayTime(LocalDateTime.now());
        voucherOrderService.save(order);
        return Result.ok(order.getId());
    }
}
