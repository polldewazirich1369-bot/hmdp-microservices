package com.hmdp.controller;

import com.hmdp.dto.Result;
import com.hmdp.service.ISearchService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

@RestController
@RequestMapping("/search")
public class SearchController {

    @Resource
    private ISearchService searchService;

    @GetMapping
    public Result search(@RequestParam("q") String keyword) {
        return searchService.search(keyword);
    }
}
