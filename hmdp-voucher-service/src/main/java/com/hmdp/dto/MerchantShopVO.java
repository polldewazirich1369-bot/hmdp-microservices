package com.hmdp.dto;

import lombok.Data;

@Data
public class MerchantShopVO {
    private Long id;
    private String name;
    private String area;
    private String address;
    private Integer voucherCount;
    private Integer usedCount;
    private Long uv;
}
