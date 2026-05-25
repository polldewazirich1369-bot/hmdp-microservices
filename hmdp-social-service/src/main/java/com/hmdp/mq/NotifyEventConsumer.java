package com.hmdp.mq;

import com.alibaba.fastjson.JSON;
import com.hmdp.api.constant.MqTopics;
import com.hmdp.api.event.NotifyEvent;
import com.hmdp.enums.NotifyType;
import com.hmdp.service.INotifyService;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Slf4j
@Component
@RocketMQMessageListener(topic = MqTopics.NOTIFY_EVENT, consumerGroup = "hmdp-social-notify-consumer")
public class NotifyEventConsumer implements RocketMQListener<String> {

    @Resource
    private INotifyService notifyService;

    @Override
    public void onMessage(String message) {
        NotifyEvent event = JSON.parseObject(message, NotifyEvent.class);
        notifyService.sendNotify(event.getUserId(), NotifyType.valueOf(event.getType()),
                event.getContent(), event.getRefId());
    }
}
