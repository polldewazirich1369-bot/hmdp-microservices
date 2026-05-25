package com.hmdp.dto;

import lombok.Data;

import javax.validation.constraints.NotNull;

@Data
public class VerifyOrderDTO {
    @NotNull(message = "订单号不能为空")
    private Long orderId;
}
