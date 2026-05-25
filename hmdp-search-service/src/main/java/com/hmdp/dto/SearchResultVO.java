package com.hmdp.dto;

import lombok.Data;

import java.util.List;

@Data
public class SearchResultVO {
    private List<?> shops;
    private List<?> blogs;
}
