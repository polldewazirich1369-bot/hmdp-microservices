package com.hmdp.mq;

import com.alibaba.fastjson.JSON;
import com.hmdp.api.constant.MqTopics;
import com.hmdp.api.event.OrderCreatedEvent;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Slf4j
@Component
public class OrderMqProducer {

    @Resource
    private RocketMQTemplate rocketMQTemplate;

    public void sendOrderCreated(OrderCreatedEvent event) {
        rocketMQTemplate.convertAndSend(MqTopics.ORDER_CREATED, JSON.toJSONString(event));
        log.info("发送订单创建消息 orderId={}", event.getOrderId());
    }
}
