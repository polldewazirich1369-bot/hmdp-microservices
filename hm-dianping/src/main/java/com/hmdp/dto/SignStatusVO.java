package com.hmdp.dto;

import lombok.Data;

@Data
public class SignStatusVO {
    /** 截至今天的连续签到天数 */
    private int continuousCount;
    /** 今天是否已签到 */
    private boolean signedToday;
}
