package com.hmdp.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.hmdp.dto.Result;
import com.hmdp.entity.Notify;
import com.hmdp.enums.NotifyType;

public interface INotifyService extends IService<Notify> {

    void sendNotify(Long userId, NotifyType type, String content, Long refId);

    Result listMyNotifies(Integer current);

    Result unreadCount();

    Result markRead(Long id);

    Result markAllRead();
}
