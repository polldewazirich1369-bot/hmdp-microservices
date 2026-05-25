package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hmdp.dto.Result;
import com.hmdp.dto.SearchResultVO;
import com.hmdp.entity.Blog;
import com.hmdp.entity.Shop;
import com.hmdp.service.IBlogService;
import com.hmdp.service.ISearchService;
import com.hmdp.service.IShopService;
import com.hmdp.utils.SystemConstants;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.List;

@Service
public class SearchServiceImpl implements ISearchService {

    @Resource
    private IShopService shopService;
    @Resource
    private IBlogService blogService;

    @Override
    public Result search(String keyword) {
        if (StrUtil.isBlank(keyword)) {
            return Result.fail("请输入搜索关键词");
        }
        SearchResultVO vo = new SearchResultVO();
        Page<Shop> shopPage = shopService.query()
                .like("name", keyword)
                .page(new Page<>(1, SystemConstants.MAX_PAGE_SIZE));
        vo.setShops(shopPage.getRecords());

        Page<Blog> blogPage = blogService.page(new Page<>(1, SystemConstants.MAX_PAGE_SIZE),
                new QueryWrapper<Blog>()
                        .like("title", keyword)
                        .or()
                        .like("content", keyword)
                        .orderByDesc("liked"));
        List<Blog> blogs = blogPage.getRecords();
        blogs.forEach(b -> {
            if (StrUtil.isNotBlank(b.getImages())) {
                b.setImages(b.getImages().split(",")[0]);
            }
        });
        vo.setBlogs(blogs);
        return Result.ok(vo);
    }
}
