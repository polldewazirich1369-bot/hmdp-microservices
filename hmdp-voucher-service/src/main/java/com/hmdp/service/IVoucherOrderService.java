package com.hmdp.service;

import com.hmdp.dto.Result;
import com.hmdp.entity.VoucherOrder;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
public interface IVoucherOrderService extends IService<VoucherOrder> {

    Result seckillVoucher(Long voucherId);

    Result queryOrderById(Long orderId);

    Result queryMyOrders();

    Result payOrder(Long orderId);

    Result useOrder(Long orderId);

    Result verifyOrder(Long orderId);

    void createVoucherOrder(VoucherOrder voucherOrder);

    void processOrderWithLock(VoucherOrder voucherOrder);
}
