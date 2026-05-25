package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import com.hmdp.api.client.ShopFeignClient;
import com.hmdp.api.client.BlogFeignClient;
import com.hmdp.dto.Result;
import com.hmdp.dto.SearchResultVO;
import com.hmdp.service.ISearchService;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.List;

@Service
public class SearchServiceImpl implements ISearchService {

    @Resource
    private ShopFeignClient shopFeignClient;
    @Resource
    private BlogFeignClient blogFeignClient;

    @Override
    public Result search(String keyword) {
        if (StrUtil.isBlank(keyword)) {
            return Result.fail("请输入搜索关键词");
        }
        SearchResultVO vo = new SearchResultVO();
        Result shopResult = shopFeignClient.searchByName(keyword);
        Result blogResult = blogFeignClient.searchByKeyword(keyword);
        vo.setShops(shopResult != null && shopResult.getData() != null ? (List<?>) shopResult.getData() : new ArrayList<>());
        vo.setBlogs(blogResult != null && blogResult.getData() != null ? (List<?>) blogResult.getData() : new ArrayList<>());
        return Result.ok(vo);
    }
}
