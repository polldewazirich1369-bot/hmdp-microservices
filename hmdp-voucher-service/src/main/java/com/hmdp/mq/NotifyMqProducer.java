package com.hmdp.mq;

import com.alibaba.fastjson.JSON;
import com.hmdp.api.constant.MqTopics;
import com.hmdp.api.event.NotifyEvent;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Slf4j
@Component
public class NotifyMqProducer {

    @Resource
    private RocketMQTemplate rocketMQTemplate;

    public void sendNotify(NotifyEvent event) {
        rocketMQTemplate.convertAndSend(MqTopics.NOTIFY_EVENT, JSON.toJSONString(event));
    }
}
