# 微服务鉴权与 Gateway 边缘认证

> **阅读时间**：约 40 分钟  
> **前置**：[MICROSERVICES.md](./MICROSERVICES.md) 第 4 节  
> **目标**：理解微服务版 JWT + Redis 双 Token 如何在 Gateway 收敛，以及下游如何恢复用户上下文。

---

## 1. 总体模型

微服务版仍采用 **JWT（无状态载体）+ Redis（有状态会话）** 混合认证：

| Token | 形态 | 存储 | 有效期 | 用途 |
|-------|------|------|--------|------|
| Access Token | JWT（含 userId、jti） | Redis `login:token:{jti}` 存 UserDTO | 15 分钟 | 每次请求 Header `authorization` |
| Refresh Token | 随机串 | Redis `login:refresh:{token}` | 7 天 | `POST /user/refresh` 换新对 |

**与单体的核心差异**：单体在 **每个请求的 Interceptor 链** 中验 JWT；微服务在 **Gateway 全局过滤器** 验 JWT，下游只读 Header。

---

## 2. 请求时序（已登录用户）

```mermaid
sequenceDiagram
    participant Client
    participant Gateway
    participant Redis
    participant UserSvc as user_service
    participant BizSvc as business_service

    Client->>Gateway: GET /user/me + authorization
    Gateway->>Gateway: GatewayPublicPathMatcher
    Gateway->>Gateway: JwtUtil.getJti(token)
    Gateway->>Redis: HGETALL login:token:jti
    Redis-->>Gateway: UserDTO fields
    Gateway->>Gateway: mutate X-User-Id/Role/Nick/Icon
    Gateway->>UserSvc: forward with headers
    UserSvc->>UserSvc: UserContextFilter -> UserHolder
    UserSvc->>UserSvc: Controller uses UserHolder
    UserSvc-->>Gateway: Result
    Gateway-->>Client: JSON
```

---

## 3. 登录 / 刷新 / 登出

### 3.1 登录

1. 客户端 `POST /user/login`（密码或验证码）— **公开路径**，Gateway 直接转发。
2. `user-service` 的 `UserServiceImpl` 校验凭证。
3. `AuthTokenService.issueTokenPair`：
   - 生成 accessJti、refreshToken
   - Redis 写入 `login:token:{jti}`、`login:refresh:{refresh}`
   - 返回 JWT accessToken + refreshToken

**关键代码**：

- `hmdp-user-service/.../AuthTokenService.java`
- `hmdp-user-service/.../UserController.java`

### 3.2 刷新

`POST /user/refresh` 携带 refreshToken → 校验 Redis → 吊销旧 accessJti → 签发新对。

### 3.3 登出

`POST /user/logout` 带 authorization → 删 access 会话与 refresh 键。

---

## 4. Gateway 侧实现

| 组件 | 路径 | 职责 |
|------|------|------|
| `GatewayAuthGlobalFilter` | `hmdp-gateway/.../GatewayAuthGlobalFilter.java` | 全局鉴权，order -100 |
| `GatewayPublicPathMatcher` | `hmdp-gateway/.../GatewayPublicPathMatcher.java` | 白名单判定 |
| `GatewaySentinelConfig` | `hmdp-gateway/.../GatewaySentinelConfig.java` | 路由级 QPS |
| `TraceIdGlobalFilter` | `hmdp-gateway/.../TraceIdGlobalFilter.java` | 链路 TraceId |

### 4.1 白名单（公开路径）摘要

- **登录相关**：`POST /user/login`、`/user/refresh`、`/user/code`
- **公开读**：店铺/券/笔记 GET；`/search/**`
- **Internal**：`/internal/**` 非 GET 放行（见第 7 节安全说明）

逻辑与单体 `LoginInterceptor.isPublicPath` 对齐，避免前端公开页 401。

### 4.2 鉴权失败行为

- 无 Token / jti 无效 / Redis 会话空 → **401**，不转发下游。
- 公开路径 → 直接 `chain.filter`，不查 Redis。

---

## 5. 下游服务：Header 契约

定义于 `hmdp-common/.../GatewayHeaders.java`：

| Header | 含义 |
|--------|------|
| `X-User-Id` | 当前用户 ID |
| `X-User-Role` | USER / MERCHANT / ADMIN |
| `X-User-Nick` | 昵称 |
| `X-User-Icon` | 头像 URL |

`UserContextFilter`（`hmdp-common/.../UserContextFilter.java`）：

- 仅当 `X-User-Id` 非空时填充 `UserHolder`
- `finally` 中 `UserHolder.removeUser()` 防线程池泄漏
- 标注 `@ConditionalOnWebApplication(SERVLET)` — **不在 Gateway 加载**

各业务服务 `MvcConfig` 注册 `RoleInterceptor`，注释说明：**JWT 已收敛 Gateway，本服务仅 RBAC**。

---

## 6. RBAC

| 角色 | 典型权限 |
|------|----------|
| USER | 发笔记、评论、领券、秒杀 |
| MERCHANT | 发券、管理自己的店铺、核销 |
| ADMIN | 全部写操作、Bloom 运维 |

实现：

- 注解 `@RequireRole`（`hmdp-common`）
- `RoleInterceptor`（各服务 `utils/RoleInterceptor.java` 或 common 拷贝）

示例：普通用户 `POST /voucher/seckill` → 403；商户可创建秒杀券。

---

## 7. 与单体鉴权对照

| 环节 | 单体 hm-dianping | 微服务 |
|------|------------------|--------|
| 验 JWT | `RefreshTokenInterceptor` | `GatewayAuthGlobalFilter` |
| 未登录拦截 | `LoginInterceptor` | Gateway 401，不到达下游 |
| 用户上下文 | Interceptor → `UserHolder` | Gateway Header → `UserContextFilter` → `UserHolder` |
| RBAC | `RoleInterceptor` | 同左（各服务） |
| Redis 会话 | 同 key 设计 | 同 key 设计 |
| Token 签发 | `AuthTokenService` in 单体 | `AuthTokenService` in user-service |

**面试表述**：认证是 **边缘 concern**，业务服务信任 Gateway 注入的身份（内网 + 仅 Gateway 对外），减少每个服务重复验签。

---

## 8. Gateway 与 Servlet 组件隔离

Gateway 是 **Reactive** 应用，不能加载 Servlet Filter / `@RestControllerAdvice` 等。

`hmdp-common` 中以下组件标注 `@ConditionalOnWebApplication(SERVLET)`：

- `UserContextFilter`、`TraceIdFilter`
- `WebExceptionAdvice`
- `CacheClient`
- `HmdpLockAutoConfiguration`

Gateway 的 `@SpringBootApplication` 扫描范围限定为：

```java
scanBasePackages = {"com.hmdp.gateway", "com.hmdp.config", "com.hmdp.utils"}
```

避免扫描 `com.hmdp.filter`、`com.hmdp.lock` 导致启动失败。

---

## 9. Internal API 安全（诚实说明）

Feign 调用的 internal 端点例如：

- `GET /internal/user/{id}` — user-service
- `GET /internal/shop/search` — shop-service
- `GET /internal/blog/search` — social-service

当前策略：

- Gateway 白名单允许 `/internal/**`（非 GET 亦放行配置需看 `GatewayPublicPathMatcher`）
- **无** Internal Token 校验（`GatewayHeaders.INTERNAL_TOKEN` 已定义未启用）
- 依赖 **内网部署 + Gateway 不对外暴露 internal 路径**

**面试加分**：可提出改进 — mTLS、Internal JWT、或仅 ClusterIP 访问 internal 端口。

---

## 10. 前端配合

静态前端 `nginx-1.18.0/html/hmdp/js/common.js`：

- axios 请求头附加 `authorization`
- Access 过期时自动 `POST /user/refresh`

API 基址：`/api` → Nginx 反代 Gateway:9000。

---

## 11. 口述模板（30 秒）

「我们采用 JWT 加 Redis 双 Token。登录在 user-service 签发，会话存 Redis。Gateway 统一验 JWT 和 jti 会话，通过后把用户 ID 和角色写到 Header，下游 Filter 放进 ThreadLocal 做 RBAC。这样业务服务不用重复验签，认证逻辑集中、易审计。」

---

## 12. 相关文档

- 单体 JWT 细节：[JWT-Redis混合认证执行流程.md](../JWT-Redis混合认证执行流程.md)（Interceptor 视角）
- 面试题：[MICROSERVICES_INTERVIEW_QA.md](./MICROSERVICES_INTERVIEW_QA.md) 鉴权章节
- 模块清单：[MICROSERVICES_MODULE_CHECKLIST.md](./MICROSERVICES_MODULE_CHECKLIST.md) gateway + user + common
