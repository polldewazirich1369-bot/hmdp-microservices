package com.hmdp.controller;

import com.hmdp.annotation.RequireRole;
import com.hmdp.bloom.BloomFilterDomain;
import com.hmdp.bloom.BloomFilterManager;
import com.hmdp.dto.Result;
import com.hmdp.enums.UserRole;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

@RestController
@RequestMapping("/admin/bloom")
@Api(tags = "布隆过滤器运维")
@RequireRole(UserRole.ADMIN)
public class BloomFilterAdminController {

    @Resource
    private BloomFilterManager bloomFilterManager;

    @PostMapping("/rebuild/{domain}")
    @ApiOperation("重建指定域布隆过滤器（ADMIN）")
    public Result rebuild(@PathVariable("domain") String domain) {
        BloomFilterDomain bloomDomain = BloomFilterDomain.fromConfigKey(domain);
        bloomFilterManager.rebuild(bloomDomain);
        return Result.ok();
    }

    @PostMapping("/rebuild-all")
    @ApiOperation("重建全部布隆过滤器（ADMIN）")
    public Result rebuildAll() {
        bloomFilterManager.rebuildAll();
        return Result.ok();
    }

    @GetMapping("/status")
    @ApiOperation("布隆过滤器状态（ADMIN）")
    public Result status() {
        return Result.ok(bloomFilterManager.status());
    }
}
