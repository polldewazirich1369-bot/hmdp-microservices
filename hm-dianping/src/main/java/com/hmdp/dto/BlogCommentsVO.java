package com.hmdp.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class BlogCommentsVO {
    private Long id;
    private Long userId;
    private String name;
    private String icon;
    private Long blogId;
    private Long parentId;
    private Long answerId;
    private String content;
    private Integer liked;
    private LocalDateTime createTime;
}
