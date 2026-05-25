package com.hmdp.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Notify;
import com.hmdp.enums.NotifyType;
import com.hmdp.mapper.NotifyMapper;
import com.hmdp.service.INotifyService;
import com.hmdp.utils.SystemConstants;
import com.hmdp.utils.UserHolder;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDateTime;

import static com.hmdp.utils.RedisConstants.NOTIFY_UNREAD_KEY;

@Service
public class NotifyServiceImpl extends ServiceImpl<NotifyMapper, Notify> implements INotifyService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public void sendNotify(Long userId, NotifyType type, String content, Long refId) {
        if (userId == null) {
            return;
        }
        UserDTO current = UserHolder.getUser();
        if (current != null && userId.equals(current.getId())) {
            return;
        }
        Notify notify = new Notify();
        notify.setUserId(userId);
        notify.setType(type.name());
        notify.setContent(content);
        notify.setRefId(refId);
        notify.setReadFlag(false);
        notify.setCreateTime(LocalDateTime.now());
        save(notify);
        stringRedisTemplate.opsForValue().increment(NOTIFY_UNREAD_KEY + userId);
    }

    @Override
    public Result listMyNotifies(Integer current) {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }
        Page<Notify> page = query()
                .eq("user_id", user.getId())
                .orderByDesc("create_time")
                .page(new Page<>(current, SystemConstants.DEFAULT_PAGE_SIZE));
        return Result.ok(page.getRecords());
    }

    @Override
    public Result unreadCount() {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.ok(0);
        }
        String key = NOTIFY_UNREAD_KEY + user.getId();
        String val = stringRedisTemplate.opsForValue().get(key);
        if (val != null) {
            return Result.ok(Integer.parseInt(val));
        }
        int count = query().eq("user_id", user.getId()).eq("read_flag", false).count();
        if (count > 0) {
            stringRedisTemplate.opsForValue().set(key, String.valueOf(count));
        }
        return Result.ok(count);
    }

    @Override
    public Result markRead(Long id) {
        UserDTO user = UserHolder.getUser();
        Notify notify = getById(id);
        if (notify == null || !notify.getUserId().equals(user.getId())) {
            return Result.fail("通知不存在");
        }
        if (!Boolean.TRUE.equals(notify.getReadFlag())) {
            notify.setReadFlag(true);
            updateById(notify);
            stringRedisTemplate.opsForValue().decrement(NOTIFY_UNREAD_KEY + user.getId());
        }
        return Result.ok();
    }

    @Override
    public Result markAllRead() {
        UserDTO user = UserHolder.getUser();
        update().set("read_flag", true)
                .eq("user_id", user.getId())
                .eq("read_flag", false)
                .update();
        stringRedisTemplate.delete(NOTIFY_UNREAD_KEY + user.getId());
        return Result.ok();
    }
}
