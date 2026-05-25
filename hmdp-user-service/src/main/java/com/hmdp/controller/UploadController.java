package com.hmdp.controller;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import com.hmdp.annotation.RequireRole;
import com.hmdp.config.UploadProperties;
import com.hmdp.dto.Result;
import com.hmdp.enums.UserRole;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.Resource;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("upload")
public class UploadController {

    private static final Set<String> ALLOWED_SUFFIX = new HashSet<>(
            Arrays.asList("jpg", "jpeg", "png", "gif", "webp"));

    @Resource
    private UploadProperties uploadProperties;

    @PostMapping("blog")
    @RequireRole({UserRole.USER, UserRole.MERCHANT, UserRole.ADMIN})
    public Result uploadImage(@RequestParam("file") MultipartFile image) {
        if (image == null || image.isEmpty()) {
            return Result.fail("文件不能为空");
        }
        if (image.getSize() > uploadProperties.getMaxFileSize()) {
            return Result.fail("文件过大，最大 " + (uploadProperties.getMaxFileSize() / 1024 / 1024) + "MB");
        }
        String originalFilename = image.getOriginalFilename();
        String suffix = StrUtil.subAfter(originalFilename, ".", true);
        if (suffix == null || !ALLOWED_SUFFIX.contains(suffix.toLowerCase())) {
            return Result.fail("仅支持 jpg/png/gif/webp 图片");
        }
        try {
            String fileName = createNewFileName(suffix);
            File target = new File(uploadProperties.getImageDir(), fileName);
            FileUtil.mkParentDirs(target);
            image.transferTo(target);
            log.debug("文件上传成功，{}", fileName);
            return Result.ok(fileName);
        } catch (IOException e) {
            throw new RuntimeException("文件上传失败", e);
        }
    }

    @GetMapping("/blog/delete")
    @RequireRole({UserRole.USER, UserRole.MERCHANT, UserRole.ADMIN})
    public Result deleteBlogImg(@RequestParam("name") String filename) {
        if (StrUtil.isBlank(filename) || filename.contains("..")) {
            return Result.fail("非法文件名");
        }
        File file = new File(uploadProperties.getImageDir(), filename);
        if (file.isDirectory()) {
            return Result.fail("错误的文件名称");
        }
        FileUtil.del(file);
        return Result.ok();
    }

    private String createNewFileName(String suffix) {
        String name = UUID.randomUUID().toString();
        int hash = name.hashCode();
        int d1 = hash & 0xF;
        int d2 = (hash >> 4) & 0xF;
        File dir = new File(uploadProperties.getImageDir(), StrUtil.format("/blogs/{}/{}", d1, d2));
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return StrUtil.format("/blogs/{}/{}/{}.{}", d1, d2, name, suffix);
    }
}
