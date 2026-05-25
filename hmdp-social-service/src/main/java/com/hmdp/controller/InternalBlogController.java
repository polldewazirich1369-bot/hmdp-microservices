package com.hmdp.controller;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hmdp.dto.Result;
import com.hmdp.entity.Blog;
import com.hmdp.service.IBlogService;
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
@RequestMapping("/internal/blog")
public class InternalBlogController {

    @Resource
    private IBlogService blogService;

    @GetMapping("/search")
    public Result searchByKeyword(@RequestParam String keyword) {
        if (StrUtil.isBlank(keyword)) {
            return Result.ok(new ArrayList<>());
        }
        Page<Blog> page = blogService.page(new Page<>(1, SystemConstants.MAX_PAGE_SIZE),
                new QueryWrapper<Blog>()
                        .like("title", keyword)
                        .or()
                        .like("content", keyword)
                        .orderByDesc("liked"));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Blog blog : page.getRecords()) {
            Map<String, Object> map = new HashMap<>();
            map.put("id", blog.getId());
            map.put("title", blog.getTitle());
            map.put("liked", blog.getLiked());
            if (StrUtil.isNotBlank(blog.getImages())) {
                map.put("images", blog.getImages().split(",")[0]);
            }
            list.add(map);
        }
        return Result.ok(list);
    }
}
