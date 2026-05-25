package com.hmdp.remote;

import cn.hutool.core.bean.BeanUtil;
import com.hmdp.api.client.UserFeignClient;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@Component
public class UserRemoteHelper {

    @Resource
    private UserFeignClient userFeignClient;

    public UserDTO getUser(Long id) {
        if (id == null) {
            return null;
        }
        Result result = userFeignClient.getUserById(id);
        if (result == null || !Boolean.TRUE.equals(result.getSuccess())) {
            return null;
        }
        return toUserDto(result.getData());
    }

    public Map<Long, UserDTO> getUserMap(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return new HashMap<>();
        }
        return ids.stream()
                .distinct()
                .map(this::getUser)
                .filter(u -> u != null && u.getId() != null)
                .collect(Collectors.toMap(UserDTO::getId, u -> u, (a, b) -> a));
    }

    private UserDTO toUserDto(Object data) {
        if (data == null) {
            return null;
        }
        if (data instanceof UserDTO) {
            return (UserDTO) data;
        }
        return BeanUtil.toBean(data, UserDTO.class);
    }
}
