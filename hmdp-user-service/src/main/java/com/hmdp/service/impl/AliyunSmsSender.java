package com.hmdp.service.impl;

import com.hmdp.service.SmsSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@Profile("prod")
public class AliyunSmsSender implements SmsSender {

    @Override
    public void sendLoginCode(String phone, String code) {
        // 生产环境对接阿里云短信；此处为占位实现，需配置 AccessKey 与模板 ID
        log.info("【Aliyun SMS】向 {} 发送验证码（请配置真实短信网关）", phone);
    }
}
