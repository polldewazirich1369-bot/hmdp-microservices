package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.dto.UserInfoUpdateDTO;
import com.hmdp.entity.UserInfo;
import com.hmdp.mapper.UserInfoMapper;
import com.hmdp.service.IUserInfoService;
import com.hmdp.service.IUserService;
import com.hmdp.utils.UserHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.time.LocalDateTime;

@Service
public class UserInfoServiceImpl extends ServiceImpl<UserInfoMapper, UserInfo> implements IUserInfoService {

    @Resource
    private IUserService userService;

    @Override
    @Transactional
    public Result updateMyInfo(UserInfoUpdateDTO dto) {
        UserDTO current = UserHolder.getUser();
        if (current == null) {
            return Result.fail("请先登录");
        }
        Long userId = current.getId();

        if (StrUtil.isNotBlank(dto.getNickName())) {
            userService.update().set("nick_name", dto.getNickName())
                    .set("update_time", LocalDateTime.now())
                    .eq("id", userId).update();
            current.setNickName(dto.getNickName());
        }
        if (StrUtil.isNotBlank(dto.getIcon())) {
            userService.update().set("icon", dto.getIcon())
                    .set("update_time", LocalDateTime.now())
                    .eq("id", userId).update();
            current.setIcon(dto.getIcon());
        }

        UserInfo info = getById(userId);
        if (info == null) {
            info = new UserInfo();
            info.setUserId(userId);
            info.setFans(0);
            info.setFollowee(0);
            info.setCredits(0);
            info.setLevel(false);
            info.setCreateTime(LocalDateTime.now());
        }
        if (dto.getCity() != null) {
            info.setCity(dto.getCity());
        }
        if (dto.getIntroduce() != null) {
            info.setIntroduce(dto.getIntroduce());
        }
        if (dto.getGender() != null) {
            info.setGender(dto.getGender());
        }
        if (dto.getBirthday() != null) {
            info.setBirthday(dto.getBirthday());
        }
        info.setUpdateTime(LocalDateTime.now());
        saveOrUpdate(info);

        info.setCreateTime(null);
        info.setUpdateTime(null);
        return Result.ok(info);
    }
}
