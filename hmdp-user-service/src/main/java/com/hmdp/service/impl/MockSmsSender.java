package com.hmdp.service.impl;

import com.hmdp.service.SmsSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@Profile("!prod")
public class MockSmsSender implements SmsSender {

    @Override
    public void sendLoginCode(String phone, String code) {
        log.debug("【Mock SMS】验证码已发送至 {}（开发环境不发送真实短信）", phone);
    }
}
