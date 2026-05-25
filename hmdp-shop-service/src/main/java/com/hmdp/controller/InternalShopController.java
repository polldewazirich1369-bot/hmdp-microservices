package com.hmdp.controller;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.service.IShopService;
import com.hmdp.utils.SystemConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/internal/shop")
public class InternalShopController {

    @Resource
    private IShopService shopService;

    @GetMapping("/search")
    public Result searchByName(@RequestParam String keyword) {
        if (StrUtil.isBlank(keyword)) {
            return Result.ok(new ArrayList<>());
        }
        Page<Shop> page = shopService.query()
                .like("name", keyword)
                .page(new Page<>(1, SystemConstants.MAX_PAGE_SIZE));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Shop shop : page.getRecords()) {
            Map<String, Object> map = new HashMap<>();
            map.put("id", shop.getId());
            map.put("name", shop.getName());
            map.put("area", shop.getArea());
            map.put("address", shop.getAddress());
            if (StrUtil.isNotBlank(shop.getImages())) {
                map.put("images", shop.getImages().split(",")[0]);
            }
            list.add(map);
        }
        return Result.ok(list);
    }
}
