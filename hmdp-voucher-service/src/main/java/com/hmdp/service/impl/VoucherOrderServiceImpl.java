package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.BooleanUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.bloom.BloomFilterDomain;
import com.hmdp.bloom.BloomFilterManager;
import com.hmdp.dto.Result;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.enums.UserRole;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.dto.UserDTO;
import com.hmdp.utils.UserHolder;
import com.hmdp.lock.DistributedLockTemplate;
import com.hmdp.lock.LockRequest;
import com.hmdp.mq.OrderMqProducer;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.utils.RateLimitHelper;
import com.hmdp.utils.RedisIdWorker;
import com.hmdp.utils.UserHolder;
import io.micrometer.core.instrument.Counter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.hmdp.utils.RedisConstants.*;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private RedisIdWorker redisIdWorker;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private DistributedLockTemplate lockTemplate;

    @Lazy
    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private RateLimitHelper rateLimitHelper;

    @Resource
    private Counter seckillSuccessCounter;

    @Resource
    private Counter seckillFailCounter;

    @Resource
    private BloomFilterManager bloomFilterManager;

    @Resource
    private OrderMqProducer orderMqProducer;

    private static final DefaultRedisScript<Long> SECKILL_SCRIPT;
    private static final DefaultRedisScript<Long> SECKILL_MQ_SCRIPT;

    static {
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        SECKILL_SCRIPT.setResultType(Long.class);
        SECKILL_MQ_SCRIPT = new DefaultRedisScript<>();
        SECKILL_MQ_SCRIPT.setLocation(new ClassPathResource("seckill-mq.lua"));
        SECKILL_MQ_SCRIPT.setResultType(Long.class);
    }

    // Redis Stream 消费者已由 RocketMQ 替代
    // @PostConstruct private void init(){ ... }

    private class VoucherOrderHandler implements Runnable {
        @Override
        public void run() {
            while (true) {
                try {
                    initStream();
                    List<MapRecord<String, Object, Object>> list = stringRedisTemplate.opsForStream().read(
                            Consumer.from(STREAM_ORDERS_GROUP, "c1"),
                            StreamReadOptions.empty().count(1).block(Duration.ofSeconds(2)),
                            StreamOffset.create(STREAM_ORDERS, ReadOffset.lastConsumed())
                    );
                    if (list == null || list.isEmpty()) {
                        continue;
                    }
                    processOrderRecord(list.get(0), false);
                } catch (Exception e) {
                    log.error("处理订单异常", e);
                    handlePendingList();
                }
            }
        }

        public void initStream() {
            Boolean exists = stringRedisTemplate.hasKey(STREAM_ORDERS);
            if (BooleanUtil.isFalse(exists)) {
                log.info("stream不存在，开始创建stream");
                stringRedisTemplate.opsForStream().createGroup(STREAM_ORDERS, ReadOffset.latest(), STREAM_ORDERS_GROUP);
                log.info("stream和group创建完毕");
                return;
            }
            StreamInfo.XInfoGroups groups = stringRedisTemplate.opsForStream().groups(STREAM_ORDERS);
            if (groups.isEmpty()) {
                log.info("group不存在，开始创建group");
                stringRedisTemplate.opsForStream().createGroup(STREAM_ORDERS, ReadOffset.latest(), STREAM_ORDERS_GROUP);
                log.info("group创建完毕");
            }
        }

        private void handlePendingList() {
            while (true) {
                try {
                    List<MapRecord<String, Object, Object>> list = stringRedisTemplate.opsForStream().read(
                            Consumer.from(STREAM_ORDERS_GROUP, "c1"),
                            StreamReadOptions.empty().count(1),
                            StreamOffset.create(STREAM_ORDERS, ReadOffset.from("0"))
                    );
                    if (list == null || list.isEmpty()) {
                        break;
                    }
                    processOrderRecord(list.get(0), true);
                } catch (Exception e) {
                    log.error("处理 pending 订单异常", e);
                    break;
                }
            }
        }
    }

    private void processOrderRecord(MapRecord<String, Object, Object> record, boolean fromPending) {
        Map<Object, Object> value = record.getValue();
        VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(value, new VoucherOrder(), true);
        try {
            handleVoucherOrder(voucherOrder);
            stringRedisTemplate.opsForStream().acknowledge(STREAM_ORDERS, STREAM_ORDERS_GROUP, record.getId());
            stringRedisTemplate.delete(STREAM_RETRY_KEY + record.getId());
        } catch (Exception e) {
            log.error("订单落库失败 orderId={}", voucherOrder.getId(), e);
            if (fromPending) {
                handleRetryOrDlq(record, e.getMessage());
            }
        }
    }

    private void handleRetryOrDlq(MapRecord<String, Object, Object> record, String errorMsg) {
        String retryKey = STREAM_RETRY_KEY + record.getId();
        Long retries = stringRedisTemplate.opsForValue().increment(retryKey);
        if (retries != null && retries == 1) {
            stringRedisTemplate.expire(retryKey, Duration.ofHours(1));
        }
        if (retries != null && retries >= STREAM_MAX_RETRIES) {
            moveToDlq(record, errorMsg);
            stringRedisTemplate.opsForStream().acknowledge(STREAM_ORDERS, STREAM_ORDERS_GROUP, record.getId());
            stringRedisTemplate.delete(retryKey);
            log.warn("订单消息超过重试上限，已转入 DLQ: {}", record.getId());
        }
    }

    private void moveToDlq(MapRecord<String, Object, Object> record, String errorMsg) {
        Map<Object, Object> payload = new HashMap<>(record.getValue());
        payload.put("error", errorMsg);
        payload.put("sourceId", record.getId().getValue());
        stringRedisTemplate.opsForStream().add(
                StreamRecords.mapBacked(payload).withStreamKey(STREAM_ORDERS_DLQ));
    }

    private void handleVoucherOrder(VoucherOrder voucherOrder) {
        LockRequest consumeLock = LockRequest.reentrant(LOCK_ORDER_CONSUME_KEY + voucherOrder.getUserId());
        lockTemplate.run(consumeLock, () -> voucherOrderService.createVoucherOrder(voucherOrder));
    }

    @Override
    public void processOrderWithLock(VoucherOrder voucherOrder) {
        handleVoucherOrder(voucherOrder);
    }

    @Override
    public Result seckillVoucher(Long voucherId) {
        if (!bloomFilterManager.mightContain(BloomFilterDomain.VOUCHER, voucherId)) {
            seckillFailCounter.increment();
            return Result.fail("优惠券不可用");
        }
        Long userId = UserHolder.getUser().getId();
        if (!rateLimitHelper.tryAcquire(LIMIT_SECKILL_GLOBAL_KEY, LIMIT_SECKILL_GLOBAL_MAX, LIMIT_SECKILL_GLOBAL_WINDOW_SECONDS)) {
            seckillFailCounter.increment();
            return Result.fail("秒杀太火爆了，请稍后再试");
        }
        if (!rateLimitHelper.tryAcquire(LIMIT_SECKILL_USER_KEY + userId, LIMIT_SECKILL_USER_MAX, LIMIT_SECKILL_USER_WINDOW_SECONDS)) {
            seckillFailCounter.increment();
            return Result.fail("操作太频繁，请稍后再试");
        }
        if (!lockTemplate.tryAcquireSemaphore(SECKILL_SEMAPHORE_KEY, 1)) {
            seckillFailCounter.increment();
            return Result.fail("秒杀并发已满，请稍后再试");
        }
        try {
            long orderId = redisIdWorker.nextId("order");
            Long result = stringRedisTemplate.execute(
                    SECKILL_MQ_SCRIPT,
                    Collections.emptyList(),
                    voucherId.toString(), userId.toString()
            );
            int r = result.intValue();
            if (r != 0) {
                seckillFailCounter.increment();
                return Result.fail(r == 1 ? "库存不足" : "不能重复下单");
            }
            orderMqProducer.sendOrderCreated(new com.hmdp.api.event.OrderCreatedEvent(orderId, userId, voucherId));
            seckillSuccessCounter.increment();
            return Result.ok(orderId);
        } finally {
            lockTemplate.releaseSemaphore(SECKILL_SEMAPHORE_KEY, 1);
        }
    }

    @Override
    public Result queryOrderById(Long orderId) {
        VoucherOrder order = getById(orderId);
        if (order == null) {
            return Result.fail("订单不存在");
        }
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("未登录");
        }
        boolean isAdmin = UserRole.ADMIN.name().equals(user.getRole());
        if (!isAdmin && !order.getUserId().equals(user.getId())) {
            return Result.fail("无权查看该订单");
        }
        return Result.ok(order);
    }

    @Override
    public Result queryMyOrders() {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("未登录");
        }
        List<VoucherOrder> orders = query()
                .eq("user_id", user.getId())
                .orderByDesc("create_time")
                .last("LIMIT 50")
                .list();
        return Result.ok(orders);
    }

    @Override
    public Result payOrder(Long orderId) {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("未登录");
        }
        VoucherOrder order = getById(orderId);
        if (order == null || !order.getUserId().equals(user.getId())) {
            return Result.fail("订单不存在");
        }
        if (order.getStatus() == null || order.getStatus() != 1) {
            return Result.fail("订单状态不可支付");
        }
        order.setStatus(2);
        order.setPayTime(java.time.LocalDateTime.now());
        order.setPayType(2);
        updateById(order);
        return Result.ok();
    }

    @Override
    public Result useOrder(Long orderId) {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("未登录");
        }
        VoucherOrder order = getById(orderId);
        if (order == null || !order.getUserId().equals(user.getId())) {
            return Result.fail("订单不存在");
        }
        if (order.getStatus() == null || order.getStatus() != 2) {
            return Result.fail("仅已支付订单可核销");
        }
        order.setStatus(3);
        order.setUseTime(java.time.LocalDateTime.now());
        updateById(order);
        return Result.ok();
    }

    @Override
    public Result verifyOrder(Long orderId) {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("未登录");
        }
        boolean isMerchant = UserRole.MERCHANT.name().equals(user.getRole())
                || UserRole.ADMIN.name().equals(user.getRole());
        if (!isMerchant) {
            return Result.fail("无权核销");
        }
        VoucherOrder order = getById(orderId);
        if (order == null) {
            return Result.fail("订单不存在");
        }
        if (order.getStatus() == null || order.getStatus() != 2) {
            return Result.fail("订单状态不可核销");
        }
        order.setStatus(3);
        order.setUseTime(java.time.LocalDateTime.now());
        updateById(order);
        return Result.ok();
    }

    @Override
    @Transactional
    public void createVoucherOrder(VoucherOrder voucherOrder) {
        LockRequest multiLock = LockRequest.multi(
                LOCK_ORDER_USER_KEY + voucherOrder.getUserId(),
                LOCK_VOUCHER_KEY + voucherOrder.getVoucherId());
        lockTemplate.run(multiLock, () -> doCreateVoucherOrder(voucherOrder));
    }

    private void doCreateVoucherOrder(VoucherOrder voucherOrder) {
        // 幂等：订单已存在则跳过
        if (getById(voucherOrder.getId()) != null) {
            log.warn("订单已存在，跳过重复落库: {}", voucherOrder.getId());
            return;
        }
        // 5.一人一单
        Long userId = voucherOrder.getUserId();

        // 5.1.查询订单
        int count = query().eq("user_id", userId).eq("voucher_id", voucherOrder.getVoucherId()).count();
        // 5.2.判断是否存在
        if (count > 0) {
            // 用户已经购买过了
            log.error("用户已经购买过一次！");
            return;
        }

        // 6.扣减库存
        boolean success = seckillVoucherService.update()
                .setSql("stock = stock - 1") // set stock = stock - 1
                .eq("voucher_id", voucherOrder.getVoucherId()).gt("stock", 0) // where id = ? and stock > 0
                .update();
        if (!success) {
            // 扣减失败
            log.error("库存不足！");
            return;
        }

        // 7.创建订单
        if (voucherOrder.getStatus() == null) {
            voucherOrder.setStatus(1);
        }
        if (voucherOrder.getCreateTime() == null) {
            voucherOrder.setCreateTime(java.time.LocalDateTime.now());
        }
        save(voucherOrder);
    }

   /*

    private BlockingQueue<VoucherOrder> orderTasks = new ArrayBlockingQueue<>(1024 * 1024);
    private class VoucherOrderHandler implements Runnable{
        @Override
        public void run() {
            while (true){
                try {
                    // 1.获取队列中的订单信息
                    VoucherOrder voucherOrder = orderTasks.take();
                    // 2.创建订单
                    handleVoucherOrder(voucherOrder);
                } catch (Exception e) {
                    log.error("处理订单异常", e);
                }
            }
        }
    }

    @Override
    public Result seckillVoucher(Long voucherId) {
        Long userId = UserHolder.getUser().getId();
        // 1.执行lua脚本
        Long result = stringRedisTemplate.execute(
                SECKILL_SCRIPT,
                Collections.emptyList(),
                voucherId.toString(), userId.toString()
        );
        int r = result.intValue();
        // 2.判断结果是否为0
        if (r != 0) {
            // 2.1.不为0 ，代表没有购买资格
            return Result.fail(r == 1 ? "库存不足" : "不能重复下单");
        }
        // 2.2.为0 ，有购买资格，把下单信息保存到阻塞队列
        VoucherOrder voucherOrder = new VoucherOrder();
        // 2.3.订单id
        long orderId = redisIdWorker.nextId("order");
        voucherOrder.setId(orderId);
        // 2.4.用户id
        voucherOrder.setUserId(userId);
        // 2.5.代金券id
        voucherOrder.setVoucherId(voucherId);
        // 2.6.放入阻塞队列
        orderTasks.add(voucherOrder);
        // 3.获取代理对象
        proxy = (IVoucherOrderService) AopContext.currentProxy()
        // 4.返回订单id
        return Result.ok(orderId);
    }*/
    /*@Override
    public Result seckillVoucher(Long voucherId) {
        // 1.查询优惠券
        SeckillVoucher voucher = seckillVoucherService.getById(voucherId);
        // 2.判断秒杀是否开始
        if (voucher.getBeginTime().isAfter(LocalDateTime.now())) {
            // 尚未开始
            return Result.fail("秒杀尚未开始！");
        }
        // 3.判断秒杀是否已经结束
        if (voucher.getEndTime().isBefore(LocalDateTime.now())) {
            // 尚未开始
            return Result.fail("秒杀已经结束！");
        }
        // 4.判断库存是否充足
        if (voucher.getStock() < 1) {
            // 库存不足
            return Result.fail("库存不足！");
        }

        Long userId = UserHolder.getUser().getId();
        // 创建锁对象
        // SimpleRedisLock lock = new SimpleRedisLock("order:" + userId, stringRedisTemplate);
        RLock lock = redissonClient.getLock("lock:order:" + userId);
        // 获取锁
        boolean isLock = lock.tryLock();
        // 判断是否获取锁成功
        if(!isLock){
            // 获取锁失败，返回错误或重试
            return Result.fail("不允许重复下单");
        }
        try {
            // 获取代理对象（事务）
            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
            return proxy.createVoucherOrder(voucherId);
        } finally {
            // 释放锁
            lock.unlock();
        }
    }*/


    /*@Transactional
    public Result createVoucherOrder(Long voucherId) {
        // 5.一人一单
        Long userId = UserHolder.getUser().getId();

        synchronized (userId.toString().intern()) {
            // 5.1.查询订单
            int count = query().eq("user_id", userId).eq("voucher_id", voucherId).count();
            // 5.2.判断是否存在
            if (count > 0) {
                // 用户已经购买过了
                return Result.fail("用户已经购买过一次！");
            }

            // 6.扣减库存
            boolean success = seckillVoucherService.update()
                    .setSql("stock = stock - 1") // set stock = stock - 1
                    .eq("voucher_id", voucherId).gt("stock", 0) // where id = ? and stock > 0
                    .update();
            if (!success) {
                // 扣减失败
                return Result.fail("库存不足！");
            }

            // 7.创建订单
            VoucherOrder voucherOrder = new VoucherOrder();
            // 7.1.订单id
            long orderId = redisIdWorker.nextId("order");
            voucherOrder.setId(orderId);
            // 7.2.用户id
            voucherOrder.setUserId(userId);
            // 7.3.代金券id
            voucherOrder.setVoucherId(voucherId);
            save(voucherOrder);

            // 7.返回订单id
            return Result.ok(orderId);
        }
    }*/
}
