package com.hmdp.controller;

import com.hmdp.dto.Result;
import com.hmdp.service.INotifyService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

@RestController
@RequestMapping("/notify")
@Api(tags = "消息通知")
public class NotifyController {

    @Resource
    private INotifyService notifyService;

    @GetMapping("/list")
    @ApiOperation("我的通知列表")
    public Result list(@RequestParam(value = "current", defaultValue = "1") Integer current) {
        return notifyService.listMyNotifies(current);
    }

    @GetMapping("/unread")
    @ApiOperation("未读数量")
    public Result unread() {
        return notifyService.unreadCount();
    }

    @PutMapping("/read/{id}")
    @ApiOperation("标记已读")
    public Result markRead(@PathVariable Long id) {
        return notifyService.markRead(id);
    }

    @PutMapping("/read-all")
    @ApiOperation("全部已读")
    public Result markAllRead() {
        return notifyService.markAllRead();
    }
}
