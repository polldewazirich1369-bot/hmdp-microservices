package com.hmdp.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "hmdp.upload")
public class UploadProperties {

    /**
     * 图片上传根目录，需与 Nginx html/hmdp/imgs 对齐
     */
    private String imageDir = "J:/CBLFreeProject/hmdp/nginx-1.18.0/html/hmdp/imgs/";

    /**
     * 单文件最大字节数，默认 2MB
     */
    private long maxFileSize = 2 * 1024 * 1024L;
}
