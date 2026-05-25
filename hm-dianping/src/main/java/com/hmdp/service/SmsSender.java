package com.hmdp.service;

public interface SmsSender {

    void sendLoginCode(String phone, String code);
}
