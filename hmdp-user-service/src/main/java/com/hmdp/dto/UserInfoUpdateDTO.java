package com.hmdp.dto;

import lombok.Data;

import javax.validation.constraints.Size;
import java.time.LocalDate;

@Data
public class UserInfoUpdateDTO {

    @Size(max = 32, message = "昵称不能超过32个字符")
    private String nickName;

    @Size(max = 64, message = "城市名称不能超过64个字符")
    private String city;

    @Size(max = 128, message = "个人介绍不能超过128个字符")
    private String introduce;

    private Boolean gender;

    private LocalDate birthday;

    @Size(max = 256, message = "头像路径过长")
    private String icon;
}
