package com.hmdp.dto;

import com.hmdp.entity.Blog;
import com.hmdp.entity.Shop;
import lombok.Data;

import java.util.List;

@Data
public class SearchResultVO {
    private List<Shop> shops;
    private List<Blog> blogs;
}
