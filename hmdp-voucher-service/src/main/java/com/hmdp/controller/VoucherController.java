package com.hmdp.controller;


import com.hmdp.annotation.RequireRole;
import com.hmdp.dto.Result;
import com.hmdp.entity.Voucher;
import com.hmdp.enums.UserRole;
import com.hmdp.service.IVoucherService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/voucher")
@Api(tags = "优惠券")
public class VoucherController {

    @Resource
    private IVoucherService voucherService;

    /**
     * 新增普通券
     * @param voucher 优惠券信息
     * @return 优惠券id
     */
    @PostMapping
    @RequireRole({UserRole.MERCHANT, UserRole.ADMIN})
    @ApiOperation("新增普通券（MERCHANT/ADMIN）")
    public Result addVoucher(@RequestBody Voucher voucher) {
        voucherService.save(voucher);
        return Result.ok(voucher.getId());
    }

    /**
     * 新增秒杀券
     * @param voucher 优惠券信息，包含秒杀信息
     * @return 优惠券id
     */
    @PostMapping("seckill")
    @RequireRole({UserRole.MERCHANT, UserRole.ADMIN})
    @ApiOperation("新增秒杀券（MERCHANT/ADMIN）")
    public Result addSeckillVoucher(@RequestBody Voucher voucher) {
        voucherService.addSeckillVoucher(voucher);
        return Result.ok(voucher.getId());
    }

    /**
     * 查询店铺的优惠券列表
     * @param shopId 店铺id
     * @return 优惠券列表
     */
    @GetMapping("/list/{shopId}")
    public Result queryVoucherOfShop(@PathVariable("shopId") Long shopId) {
       return voucherService.queryVoucherOfShop(shopId);
    }

    @PostMapping("/{id}/claim")
    @ApiOperation("领取普通券")
    public Result claimVoucher(@PathVariable("id") Long voucherId) {
        return voucherService.claimVoucher(voucherId);
    }
}
