package com.hmdp.service.impl;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.LoginTokenVO;
import com.hmdp.dto.RefreshTokenDTO;
import com.hmdp.dto.Result;
import com.hmdp.dto.SignStatusVO;
import com.hmdp.entity.User;
import com.hmdp.entity.UserInfo;
import com.hmdp.mapper.UserMapper;
import com.hmdp.service.AuthTokenService;
import com.hmdp.service.IUserInfoService;
import com.hmdp.service.IUserService;
import com.hmdp.service.SmsSender;
import com.hmdp.enums.UserRole;
import com.hmdp.utils.JwtUtil;
import com.hmdp.utils.PasswordEncoder;
import com.hmdp.lock.DistributedLockTemplate;
import com.hmdp.lock.LockAcquireException;
import com.hmdp.lock.LockRequest;
import com.hmdp.utils.RateLimitHelper;
import com.hmdp.utils.RegexUtils;
import com.hmdp.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;
import static com.hmdp.utils.SystemConstants.USER_NICK_NAME_PREFIX;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private JwtUtil jwtUtil;

    @Resource
    private RateLimitHelper rateLimitHelper;

    @Resource
    private AuthTokenService authTokenService;

    @Resource
    private SmsSender smsSender;

    @Resource
    private IUserInfoService userInfoService;

    @Resource
    private DistributedLockTemplate lockTemplate;

    @Override
    public Result sendCode(String phone, HttpSession session, HttpServletRequest request) {
        // 1.校验手机号
        if (RegexUtils.isPhoneInvalid(phone)) {
            return Result.fail("手机号格式错误！");
        }
        String clientIp = request.getRemoteAddr();
        if (!rateLimitHelper.tryAcquireSmsCode(phone, clientIp)) {
            return Result.fail("发送太频繁，请稍后再试");
        }
        // 3.符合，生成验证码
        String code = RandomUtil.randomNumbers(6);

        // 4.保存验证码到 redis
        stringRedisTemplate.opsForValue().set(LOGIN_CODE_KEY + phone, code, LOGIN_CODE_TTL, TimeUnit.MINUTES);

        // 5.发送验证码（开发 Mock / 生产阿里云）
        smsSender.sendLoginCode(phone, code);
        return Result.ok();
    }

    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        String phone = loginForm.getPhone();
        if (RegexUtils.isPhoneInvalid(phone)) {
            return Result.fail("手机号格式错误！");
        }
        if (StrUtil.isNotBlank(loginForm.getPassword())) {
            return loginByPassword(phone, loginForm.getPassword());
        }
        if (StrUtil.isNotBlank(loginForm.getCode())) {
            return loginByCode(phone, loginForm.getCode());
        }
        return Result.fail("请输入验证码或密码");
    }

    private Result loginByCode(String phone, String code) {
        String cacheCode = stringRedisTemplate.opsForValue().get(LOGIN_CODE_KEY + phone);
        if (cacheCode == null || !cacheCode.equals(code)) {
            return Result.fail("验证码错误");
        }
        User user = query().eq("phone", phone).one();
        if (user == null) {
            user = createUserWithPhone(phone);
        }
        stringRedisTemplate.delete(LOGIN_CODE_KEY + phone);
        return issueLoginTokens(user);
    }

    private Result loginByPassword(String phone, String rawPassword) {
        if (!rateLimitHelper.tryAcquire(
                LIMIT_LOGIN_FAIL_KEY + phone,
                LIMIT_LOGIN_FAIL_MAX,
                LIMIT_LOGIN_FAIL_WINDOW_SECONDS)) {
            return Result.fail("登录失败次数过多，请稍后再试");
        }
        User user = query().eq("phone", phone).one();
        if (user == null) {
            return Result.fail("用户不存在");
        }
        if (StrUtil.isBlank(user.getPassword())) {
            return Result.fail("该账号未设置密码，请使用验证码登录");
        }
        if (!PasswordEncoder.matches(user.getPassword(), rawPassword)) {
            return Result.fail("手机号或密码错误");
        }
        return issueLoginTokens(user);
    }

    private Result issueLoginTokens(User user) {
        if (StrUtil.isBlank(user.getRole())) {
            user.setRole(UserRole.USER.name());
        }
        LoginTokenVO tokens = authTokenService.issueTokenPair(user);
        return Result.ok(tokens);
    }

    @Override
    public Result refreshToken(RefreshTokenDTO form) {
        String refreshToken = form.getRefreshToken();
        String refreshKey = LOGIN_REFRESH_KEY + refreshToken;
        Map<Object, Object> refreshMap = stringRedisTemplate.opsForHash().entries(refreshKey);
        if (refreshMap.isEmpty()) {
            return Result.fail("Refresh Token 无效或已过期");
        }
        Long userId = Long.valueOf(refreshMap.get("userId").toString());
        User user = getById(userId);
        if (user == null) {
            return Result.fail("用户不存在");
        }
        authTokenService.revokeRefreshToken(refreshToken);
        return Result.ok(authTokenService.issueTokenPair(user));
    }

    @Override
    public Result sign() {
        Long userId = UserHolder.getUser().getId();
        LocalDateTime now = LocalDateTime.now();
        String keySuffix = now.format(DateTimeFormatter.ofPattern(":yyyyMM"));
        String key = USER_SIGN_KEY + userId + keySuffix;
        int dayOfMonth = now.getDayOfMonth();
        stringRedisTemplate.opsForValue().setBit(key, dayOfMonth - 1, true);
        SignStatusVO status = buildSignStatus(userId, now);
        tryGrantSignReward(userId, now, status);
        return Result.ok(status);
    }

    @Override
    public Result signCount() {
        Long userId = UserHolder.getUser().getId();
        return Result.ok(buildSignStatus(userId, LocalDateTime.now()));
    }

    private SignStatusVO buildSignStatus(Long userId, LocalDateTime now) {
        String keySuffix = now.format(DateTimeFormatter.ofPattern(":yyyyMM"));
        String key = USER_SIGN_KEY + userId + keySuffix;
        int dayOfMonth = now.getDayOfMonth();
        SignStatusVO status = new SignStatusVO();
        boolean signedToday = Boolean.TRUE.equals(
                stringRedisTemplate.opsForValue().getBit(key, dayOfMonth - 1));
        status.setSignedToday(signedToday);
        UserInfo info = userInfoService.getById(userId);
        status.setCredits(info != null && info.getCredits() != null ? info.getCredits() : 0);
        if (!signedToday) {
            status.setContinuousCount(0);
            return status;
        }
        int count = 0;
        for (int i = dayOfMonth - 1; i >= 0; i--) {
            if (Boolean.TRUE.equals(stringRedisTemplate.opsForValue().getBit(key, i))) {
                count++;
            } else {
                break;
            }
        }
        status.setContinuousCount(count);
        return status;
    }

    private void tryGrantSignReward(Long userId, LocalDateTime now, SignStatusVO status) {
        if (status.getContinuousCount() < 7) {
            return;
        }
        String rewardKey = SIGN_REWARD_KEY + userId + now.format(DateTimeFormatter.ofPattern(":yyyyMM"));
        try {
            lockTemplate.run(LockRequest.redLock(rewardKey), () -> grantSignRewardOnce(userId, now, status, rewardKey));
        } catch (LockAcquireException e) {
            log.debug("签到奖励 RedLock 获取失败 userId={}", userId);
        }
    }

    private void grantSignRewardOnce(Long userId, LocalDateTime now, SignStatusVO status, String rewardKey) {
        Boolean granted = stringRedisTemplate.opsForValue().setIfAbsent(rewardKey, "1");
        if (!Boolean.TRUE.equals(granted)) {
            return;
        }
        UserInfo info = userInfoService.getById(userId);
        if (info == null) {
            info = new UserInfo();
            info.setUserId(userId);
            info.setFans(0);
            info.setFollowee(0);
            info.setCredits(0);
            info.setLevel(false);
            info.setCreateTime(now);
        }
        int credits = info.getCredits() == null ? 0 : info.getCredits();
        info.setCredits(credits + 10);
        info.setUpdateTime(now);
        userInfoService.saveOrUpdate(info);
        status.setCredits(info.getCredits());
        status.setRewardGranted(true);
        status.setRewardMessage("连续签到7天，获得10积分！");
    }

    @Override
    public Result logout(String token) {
        if (StrUtil.isBlank(token)) {
            return Result.fail("未登录");
        }
        String jti = jwtUtil.getJti(token);
        if (StrUtil.isBlank(jti)) {
            return Result.fail("Token无效");
        }
        Map<Object, Object> session = stringRedisTemplate.opsForHash().entries(LOGIN_USER_KEY + jti);
        authTokenService.revokeByAccessJti(jti, session);
        return Result.ok();
    }

    private User createUserWithPhone(String phone) {
        // 1.创建用户
        User user = new User();
        user.setPhone(phone);
        user.setNickName(USER_NICK_NAME_PREFIX + RandomUtil.randomString(10));
        user.setRole(UserRole.USER.name());
        save(user);
        return user;
    }
}
