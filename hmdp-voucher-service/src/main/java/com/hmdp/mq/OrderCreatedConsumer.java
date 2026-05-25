package com.hmdp.mq;

import com.alibaba.fastjson.JSON;
import com.hmdp.api.constant.MqTopics;
import com.hmdp.api.event.OrderCreatedEvent;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.api.enums.NotifyType;
import com.hmdp.api.event.NotifyEvent;
import com.hmdp.service.IVoucherOrderService;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Slf4j
@Component
@RocketMQMessageListener(topic = MqTopics.ORDER_CREATED, consumerGroup = "hmdp-voucher-order-consumer")
public class OrderCreatedConsumer implements RocketMQListener<String> {

    @Resource
    private IVoucherOrderService voucherOrderService;
    @Resource
    private NotifyMqProducer notifyMqProducer;

    @Override
    public void onMessage(String message) {
        OrderCreatedEvent event = JSON.parseObject(message, OrderCreatedEvent.class);
        VoucherOrder order = new VoucherOrder();
        order.setId(event.getOrderId());
        order.setUserId(event.getUserId());
        order.setVoucherId(event.getVoucherId());
        voucherOrderService.processOrderWithLock(order);
        notifyMqProducer.sendNotify(new NotifyEvent(event.getUserId(), NotifyType.SECKILL.name(),
                "秒杀订单已创建，订单号：" + event.getOrderId(), event.getOrderId()));
    }
}
