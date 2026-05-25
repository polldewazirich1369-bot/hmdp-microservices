package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.BlogCommentsVO;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Blog;
import com.hmdp.entity.BlogComments;
import com.hmdp.entity.User;
import com.hmdp.enums.NotifyType;
import com.hmdp.mapper.BlogCommentsMapper;
import com.hmdp.service.IBlogCommentsService;
import com.hmdp.service.IBlogService;
import com.hmdp.service.INotifyService;
import com.hmdp.service.IUserService;
import com.hmdp.utils.SystemConstants;
import com.hmdp.utils.UserHolder;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class BlogCommentsServiceImpl extends ServiceImpl<BlogCommentsMapper, BlogComments> implements IBlogCommentsService {

    @Resource
    private IUserService userService;

    @Resource
    private IBlogService blogService;

    @Resource
    private INotifyService notifyService;

    @Override
    public Result saveComment(BlogComments comment) {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }
        if (comment.getBlogId() == null || StrUtil.isBlank(comment.getContent())) {
            return Result.fail("评论内容不能为空");
        }
        Long parentId = comment.getParentId() == null ? 0L : comment.getParentId();
        if (parentId > 0) {
            BlogComments parent = getById(parentId);
            if (parent == null || !parent.getBlogId().equals(comment.getBlogId())) {
                return Result.fail("回复目标不存在");
            }
            comment.setAnswerId(parent.getUserId());
        } else {
            comment.setAnswerId(comment.getAnswerId() == null ? 0L : comment.getAnswerId());
        }
        comment.setUserId(user.getId());
        comment.setParentId(parentId);
        comment.setLiked(0);
        comment.setStatus(false);
        comment.setCreateTime(LocalDateTime.now());
        comment.setUpdateTime(LocalDateTime.now());
        save(comment);
        Blog blog = blogService.getById(comment.getBlogId());
        if (blog != null && !blog.getUserId().equals(user.getId())) {
            User u = userService.getById(user.getId());
            String name = u != null ? u.getNickName() : "有人";
            notifyService.sendNotify(blog.getUserId(), NotifyType.COMMENT,
                    name + " 评论了你的笔记《" + blog.getTitle() + "》", comment.getBlogId());
        }
        return Result.ok(comment.getId());
    }

    @Override
    public Result deleteComment(Long id) {
        UserDTO user = UserHolder.getUser();
        BlogComments comment = getById(id);
        if (comment == null) {
            return Result.fail("评论不存在");
        }
        if (!comment.getUserId().equals(user.getId())) {
            return Result.fail("无权删除");
        }
        removeById(id);
        if (comment.getParentId() == null || comment.getParentId() == 0) {
            remove(lambdaQuery().eq(BlogComments::getParentId, id));
        }
        return Result.ok();
    }

    @Override
    public Result queryCommentsByBlogId(Long blogId, Integer current) {
        Page<BlogComments> page = query()
                .eq("blog_id", blogId)
                .eq("parent_id", 0)
                .orderByDesc("create_time")
                .page(new Page<>(current, SystemConstants.DEFAULT_PAGE_SIZE));
        List<BlogComments> records = page.getRecords();
        if (records.isEmpty()) {
            return Result.ok(Collections.emptyList());
        }
        List<Long> topIds = records.stream().map(BlogComments::getId).collect(Collectors.toList());
        List<BlogComments> replies = query()
                .eq("blog_id", blogId)
                .in("parent_id", topIds)
                .orderByAsc("create_time")
                .list();

        Set<Long> userIds = records.stream().map(BlogComments::getUserId).collect(Collectors.toSet());
        replies.forEach(r -> userIds.add(r.getUserId()));
        replies.forEach(r -> {
            if (r.getAnswerId() != null && r.getAnswerId() > 0) {
                userIds.add(r.getAnswerId());
            }
        });
        Map<Long, User> userMap = userService.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        Map<Long, List<BlogCommentsVO>> replyMap = replies.stream()
                .map(r -> toVo(r, userMap))
                .collect(Collectors.groupingBy(BlogCommentsVO::getParentId));

        List<BlogCommentsVO> vos = records.stream().map(c -> {
            BlogCommentsVO vo = toVo(c, userMap);
            vo.setReplies(replyMap.getOrDefault(c.getId(), Collections.emptyList()));
            return vo;
        }).collect(Collectors.toList());
        return Result.ok(vos);
    }

    private BlogCommentsVO toVo(BlogComments c, Map<Long, User> userMap) {
        BlogCommentsVO vo = BeanUtil.copyProperties(c, BlogCommentsVO.class);
        User u = userMap.get(c.getUserId());
        if (u != null) {
            vo.setName(u.getNickName());
            vo.setIcon(u.getIcon());
        }
        if (c.getAnswerId() != null && c.getAnswerId() > 0) {
            User answerUser = userMap.get(c.getAnswerId());
            if (answerUser != null) {
                vo.setReplyToName(answerUser.getNickName());
            }
        }
        return vo;
    }
}
