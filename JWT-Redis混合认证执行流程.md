# 黑马点评 JWT + Redis 混合认证执行流程

本文档说明 `hm-dianping` 项目中 **JWT + Redis 混合登录** 的完整代码执行流程，便于理解、调试与写简历。

---

## 1. 方案概述

### 1.1 为什么用混合方案？

| 组件 | 职责 |
|------|------|
| **JWT** | 签发带签名的登录凭证，防伪造、防篡改，携带 `jti`（会话 ID）和 `userId` |
| **Redis** | 存储用户快照（id、昵称、头像），支持会话续期与登出立即失效 |
| **双拦截器** | 先解析 Token 刷新会话，再校验是否登录 |

纯 JWT 难以立刻登出（Token 在过期前始终自证合法）；纯 Redis + 随机 UUID 无法验签。混合方案兼顾两者优点。

### 1.2 核心数据

**JWT Payload（最小集）：**

```json
{
  "jti": "a1b2c3d4e5f6...",
  "userId": 1,
  "exp": 1716192000
}
```

**Redis 会话：**

```
Key:   login:token:{jti}
Type:  Hash
Value: { id, nickName, icon }
TTL:   30 分钟（滑动续期）
```

**前端存储：**

```
sessionStorage.token = JWT 字符串
请求头: authorization: {JWT}
```

---

## 2. 涉及文件一览

| 文件 | 作用 |
|------|------|
| `config/JwtProperties.java` | 读取 `jwt.secret`、`jwt.ttl-minutes` |
| `utils/JwtUtil.java` | JWT 签发、验签、提取 jti |
| `utils/RedisConstants.java` | Redis Key 前缀与 TTL 常量 |
| `service/impl/UserServiceImpl.java` | 登录、登出业务逻辑 |
| `utils/RefreshTokenInterceptor.java` | 解析 JWT、查 Redis、续期、写入 UserHolder |
| `utils/LoginInterceptor.java` | 校验 UserHolder 是否有用户，无则 401 |
| `config/MvcConfig.java` | 注册双拦截器及白名单 |
| `controller/UserController.java` | 登录/登出/个人信息 API |
| `utils/UserHolder.java` | ThreadLocal 保存当前请求用户 |
| `resources/application.yaml` | JWT 与 Redis 配置 |
| `nginx-1.18.0/html/hmdp/js/common.js` | 前端携带 Token |

---

## 3. 配置说明

`application.yaml` 片段：

```yaml
spring:
  redis:
    host: 127.0.0.1
    port: 16379
    password: 123456

jwt:
  secret: hmdp-jwt-secret-key-change-in-prod
  ttl-minutes: 30
```

`RedisConstants.java`：

```java
LOGIN_USER_KEY = "login:token:"
LOGIN_USER_TTL = 30L   // 分钟，与 jwt.ttl-minutes 保持一致
LOGIN_CODE_KEY = "login:code:"
LOGIN_CODE_TTL = 2L    // 验证码有效期 2 分钟
```

---

## 4. 流程一：发送验证码

**接口：** `POST /user/code?phone=13800138000`

**执行路径：**

```
UserController.sendCode()
  → UserServiceImpl.sendCode()
```

**步骤：**

1. `RegexUtils.isPhoneInvalid(phone)` 校验手机号格式
2. `RandomUtil.randomNumbers(6)` 生成 6 位验证码
3. 写入 Redis：`SET login:code:{phone} {code} EX 120`
4. 开发环境在日志中打印验证码（模拟短信）
5. 返回 `Result.ok()`

此阶段不涉及 JWT。

---

## 5. 流程二：登录（核心）

**接口：** `POST /user/login`

**请求体：**

```json
{
  "phone": "13800138000",
  "code": "123456"
}
```

**执行路径：**

```
UserController.login()
  → UserServiceImpl.login()
    → JwtUtil.createToken()
```

**时序图：**

```mermaid
sequenceDiagram
    participant FE as 前端
    participant UC as UserController
    participant US as UserServiceImpl
    participant DB as MySQL
    participant Redis as Redis
    participant JWT as JwtUtil

    FE->>UC: POST /user/login
    UC->>US: login(loginForm)
    US->>US: 校验手机号格式
    US->>Redis: GET login:code:{phone}
    US->>US: 比对验证码
    US->>DB: SELECT * FROM tb_user WHERE phone=?
    alt 用户不存在
        US->>DB: INSERT 新用户
    end
    US->>US: 生成 jti = UUID
    US->>Redis: HSET login:token:{jti} {id,nickName,icon}
    US->>Redis: EXPIRE login:token:{jti} 30min
    US->>JWT: createToken(jti, userId)
    JWT-->>US: JWT 字符串
    US-->>UC: Result.ok(jwt)
    UC-->>FE: { success: true, data: "eyJ..." }
    FE->>FE: sessionStorage.setItem("token", jwt)
```

**代码关键步骤（UserServiceImpl.login）：**

```java
// 1. 校验手机号
// 2. 从 Redis 取验证码并比对
// 3. 查库，不存在则自动注册
// 4. 生成会话 ID
String jti = UUID.randomUUID().toString(true);

// 5. 用户信息写入 Redis Hash
String tokenKey = LOGIN_USER_KEY + jti;  // login:token:{jti}
stringRedisTemplate.opsForHash().putAll(tokenKey, userMap);
stringRedisTemplate.expire(tokenKey, LOGIN_USER_TTL, TimeUnit.MINUTES);

// 6. 签发 JWT（只放 jti + userId，不放昵称头像）
String token = jwtUtil.createToken(jti, user.getId());

// 7. 返回 JWT 给前端
return Result.ok(token);
```

**JwtUtil.createToken 内部：**

```java
Jwts.builder()
    .setId(jti)                              // JWT 标准字段 jti
    .claim("userId", userId)                 // 自定义声明
    .signWith(HS256, secret)                 // 密钥签名
    .setExpiration(now + ttlMinutes)         // 过期时间
    .compact();
```

**设计要点：**

- 返回给前端的是 **JWT**，不是 jti 本身
- 完整用户信息在 **Redis**，不在 JWT Payload 里
- jti 是 JWT 与 Redis 之间的桥梁

---

## 6. 流程三：携带 Token 访问受保护接口

**示例：** `GET /user/me`（需登录）

**前端（common.js）：**

```javascript
axios.interceptors.request.use(config => {
  if (token) config.headers['authorization'] = token;
  return config;
});
```

**执行路径（每个请求都会经过）：**

```
RefreshTokenInterceptor.preHandle()   [order=0，先执行]
  → LoginInterceptor.preHandle()      [order=1，后执行]
    → UserController.me()
      → UserHolder.getUser()
```

**时序图：**

```mermaid
sequenceDiagram
    participant FE as 前端
    participant RT as RefreshTokenInterceptor
    participant JWT as JwtUtil
    participant Redis as Redis
    participant LH as UserHolder
    participant LI as LoginInterceptor
    participant Ctrl as Controller

    FE->>RT: GET /user/me, Header: authorization=JWT
    RT->>JWT: getJti(token)
    JWT->>JWT: 验签 + 解析 exp
    JWT-->>RT: jti
    RT->>Redis: HGETALL login:token:{jti}
    Redis-->>RT: {id, nickName, icon}
    RT->>LH: saveUser(userDTO)
    RT->>Redis: EXPIRE login:token:{jti} 30min（续期）
    RT->>LI: 放行
    LI->>LH: getUser()
    alt UserHolder 有用户
        LI->>Ctrl: 放行
        Ctrl->>LH: getUser()
        Ctrl-->>FE: 用户信息
    else UserHolder 为空
        LI-->>FE: HTTP 401
    end
    RT->>LH: afterCompletion → removeUser()
```

### 6.1 RefreshTokenInterceptor 逐步说明

| 步骤 | 代码逻辑 | 失败时行为 |
|------|----------|------------|
| 1 | 取 Header `authorization` | 无 Token → 直接放行 |
| 2 | `jwtUtil.getJti(token)` 验签并取 jti | 验签失败/过期 → 放行（不写入 UserHolder） |
| 3 | `Redis HGETALL login:token:{jti}` | Redis 无数据（已登出）→ 放行 |
| 4 | 转 UserDTO，`UserHolder.saveUser()` | — |
| 5 | `EXPIRE` 续期 30 分钟 | 滑动过期 |
| 6 | 请求结束后 `UserHolder.removeUser()` | 防止 ThreadLocal 泄漏 |

### 6.2 LoginInterceptor 逐步说明

| 步骤 | 代码逻辑 |
|------|----------|
| 1 | `UserHolder.getUser()` 是否为空 |
| 2 | 为空 → `response.setStatus(401)`，拦截 |
| 3 | 不为空 → 放行到 Controller |

### 6.3 白名单（无需登录）

在 `MvcConfig` 中配置，`LoginInterceptor` 不拦截：

```
/shop/**
/voucher/**
/shop-type/**
/upload/**
/blog/hot
/user/code
/user/login
```

注意：`RefreshTokenInterceptor` 仍会对白名单路径执行，若有 Token 会刷新会话，但不会强制要求登录。

---

## 7. 流程四：登出

**接口：** `POST /user/logout`

**请求头：** `authorization: {JWT}`

**执行路径：**

```
UserController.logout()
  → UserServiceImpl.logout(token)
    → JwtUtil.getJti(token)
    → Redis DEL login:token:{jti}
```

**时序图：**

```mermaid
sequenceDiagram
    participant FE as 前端
    participant UC as UserController
    participant US as UserServiceImpl
    participant JWT as JwtUtil
    participant Redis as Redis

    FE->>UC: POST /user/logout, Header: JWT
    UC->>US: logout(token)
    US->>JWT: getJti(token)
    JWT-->>US: jti
    US->>Redis: DEL login:token:{jti}
    US-->>FE: Result.ok()
    FE->>FE: sessionStorage.removeItem("token")
```

**登出后再访问 /user/me：**

1. 前端若仍带旧 JWT → `RefreshTokenInterceptor` 验签通过，取到 jti
2. Redis 中 `login:token:{jti}` 已被删除 → `userMap.isEmpty()` → 不写入 UserHolder
3. `LoginInterceptor` 发现 UserHolder 为空 → **401**

这就是混合方案解决「纯 JWT 登出困难」的方式：**JWT 还在，但 Redis 会话已死**。

---

## 8. 三种典型场景对比

### 8.1 正常访问

```
JWT 有效 + Redis 有会话 → UserHolder 有用户 → 200
```

### 8.2 Token 被篡改

```
JwtUtil.parseToken() 验签失败 → getJti 返回 null → UserHolder 为空 → 401
```

### 8.3 已登出但客户端仍持有 JWT

```
JWT 验签通过 → Redis 无 login:token:{jti} → UserHolder 为空 → 401
```

### 8.4 JWT 过期

```
parseToken 抛出异常 → getJti 返回 null → UserHolder 为空 → 401
```

### 8.5 未登录访问需登录接口

```
无 authorization 头 → RefreshTokenInterceptor 直接放行 → UserHolder 为空 → 401
```

---

## 9. JWT 与 Redis 职责分工（总结）

```
┌─────────────────────────────────────────────────────────┐
│                        登录成功                          │
├────────────────────────┬────────────────────────────────┤
│         Redis          │              JWT               │
├────────────────────────┼────────────────────────────────┤
│ login:token:{jti}      │ eyJhbGci...（含 jti, userId）   │
│ → id, nickName, icon   │ → 防伪造、携带会话索引           │
│ → 可删（登出）          │ → 有过期时间                   │
│ → 可续期（滑动 TTL）    │ → 不能单独代表「仍在线」         │
└────────────────────────┴────────────────────────────────┘

后续请求 = 验 JWT（真的假的） + 查 Redis（还有没有效） + 写 UserHolder（本次请求用）
```

---

## 10. 业务代码如何获取当前用户

任意 Service / Controller 中：

```java
UserDTO user = UserHolder.getUser();
Long userId = user.getId();
```

`UserHolder` 使用 `ThreadLocal`，仅在单次 HTTP 请求内有效；请求结束由 `RefreshTokenInterceptor.afterCompletion()` 清理。

---

## 11. 与改造前的差异

| 项目 | 改造前 | 改造后（JWT + Redis） |
|------|--------|----------------------|
| 返回给前端 | 随机 UUID | JWT 字符串 |
| Redis Key | `login:token:{UUID}` | `login:token:{jti}` |
| 拦截器查 Redis | Header 值直接当 Key | 先验 JWT 取 jti，再查 Redis |
| 防伪造 | 无（UUID 可猜测） | JWT 签名验证 |
| 登出 | 未实现 | 删 Redis 会话 |
| 前端改动 | — | 无（仍用 authorization 头） |

---

## 12. 本地验证步骤

1. 启动 MySQL（3307）、Redis（16379）
2. 启动后端：`java -jar hm-dianping-0.0.1-SNAPSHOT.jar`（建议 JDK 17）
3. 启动 Nginx 前端（8080）

```bash
# 1. 发送验证码
POST http://localhost:8081/user/code?phone=13800138000

# 2. 登录（从日志看验证码）
POST http://localhost:8081/user/login
Body: {"phone":"13800138000","code":"xxxxxx"}

# 3. 带 Token 访问
GET http://localhost:8081/user/me
Header: authorization: {上一步返回的 JWT}

# 4. 登出
POST http://localhost:8081/user/logout
Header: authorization: {JWT}

# 5. 再次访问 /user/me → 应返回 401
```

Redis 中可观察：

```bash
KEYS login:token:*
HGETALL login:token:{jti}
TTL login:token:{jti}
```

---

## 13. 简历描述参考

> 采用 JWT + Redis 混合认证：登录时签发 JWT（HS256 签名，Payload 含 jti/userId），用户信息缓存至 Redis（`login:token:{jti}`）；双拦截器链实现 Token 验签、会话续期与登录保护；登出时删除 Redis 会话，实现 Token 立即失效，支持集群部署下的无 Session 粘滞登录。
