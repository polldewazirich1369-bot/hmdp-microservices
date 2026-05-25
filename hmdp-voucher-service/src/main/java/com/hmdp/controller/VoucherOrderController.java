package com.hmdp.controller;


import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.hmdp.annotation.RequireRole;
import com.hmdp.dto.Result;
import com.hmdp.dto.VerifyOrderDTO;
import com.hmdp.enums.UserRole;
import com.hmdp.service.IVoucherOrderService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.validation.Valid;

@RestController
@RequestMapping("/voucher-order")
public class VoucherOrderController {

    @Resource
    private IVoucherOrderService voucherOrderService;

    @PostMapping("seckill/{id}")
    @SentinelResource("seckillVoucher")
    public Result seckillVoucher(@PathVariable("id") Long voucherId) {
        return voucherOrderService.seckillVoucher(voucherId);
    }

    @GetMapping("/my")
    public Result queryMyOrders() {
        return voucherOrderService.queryMyOrders();
    }

    @PostMapping("/pay/{id}")
    public Result payOrder(@PathVariable("id") Long orderId) {
        return voucherOrderService.payOrder(orderId);
    }

    @PostMapping("/use/{id}")
    public Result useOrder(@PathVariable("id") Long orderId) {
        return voucherOrderService.useOrder(orderId);
    }

    @PostMapping("/verify")
    @RequireRole({UserRole.MERCHANT, UserRole.ADMIN})
    public Result verifyOrder(@Valid @RequestBody VerifyOrderDTO dto) {
        return voucherOrderService.verifyOrder(dto.getOrderId());
    }

    @GetMapping("/{id}")
    public Result queryOrder(@PathVariable("id") Long orderId) {
        return voucherOrderService.queryOrderById(orderId);
    }
}
