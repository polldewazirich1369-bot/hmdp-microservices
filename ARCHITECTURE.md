# hm-dianping 架构说明

> **注意**：本文描述 **legacy 单体** `hm-dianping`（端口 8081、单库 `hmdp`、Redis Stream 秒杀）。  
> **微服务架构**见 [docs/MICROSERVICES_STUDY_GUIDE.md](docs/MICROSERVICES_STUDY_GUIDE.md) 与 [docs/MICROSERVICES_VS_MONOLITH.md](docs/MICROSERVICES_VS_MONOLITH.md)。

## 1. 系统概览

单体 Spring Boot 应用 + Redis + MySQL + Nginx 静态前端，端口 **8081**（后端）/ **8080**（前端）。

```mermaid
flowchart TB
    Client[浏览器/前端] --> Nginx[Nginx :8080]
    Nginx --> API[hm-dianping :8081]
    API --> MySQL[(MySQL hmdp)]
    API --> Redis[(Redis)]
    API --> Stream[Redis Stream 异步下单]
```

## 2. 认证架构（JWT + Redis 混合，双 Token）

- **Access Token**（JWT，15min）：携带 `jti` + `userId`，会话存 `login:token:{jti}`
- **Refresh Token**（随机串，7d）：仅存 Redis `login:refresh:{token}`，支持轮换
- 登录返回 `{ accessToken, refreshToken, expiresIn }`
- `POST /user/refresh` 用 Refresh Token 换新对；登出同时删除两者
- **RefreshTokenInterceptor**：解析 Access JWT → 查 Redis → 续期
- **LoginInterceptor** / **RoleInterceptor**：见下文

详见 [JWT-Redis混合认证执行流程.md](./JWT-Redis混合认证执行流程.md)

## 3. 缓存策略

| 问题 | 方案 | 实现 |
|------|------|------|
| 穿透 | 空值缓存 + Bloom Filter | `CacheClient` + [`BloomFilterManager`](hm-dianping/src/main/java/com/hmdp/bloom/BloomFilterManager.java) |
| 击穿 | 逻辑过期 + 异步重建 | 热门店铺 `cache:shop:hot:{id}` |
| 雪崩 | 随机 TTL | `CacheClient.randomTtl()` |
| 预热 | 启动加载 | `CacheWarmupRunner` + `bloomFilterManager.rebuildAll()` |

### 布隆过滤器（企业级）

- **统一管理**：[`BloomFilterManager`](hm-dianping/src/main/java/com/hmdp/bloom/BloomFilterManager.java) + [`BloomFilterProperties`](hm-dianping/src/main/java/com/hmdp/config/BloomFilterProperties.java)
- **覆盖域**：`shop:bloom`（店铺详情）、`blog:bloom`（笔记详情/收藏）、`voucher:bloom`（领券/秒杀）
- **写入时机**：启动全量 rebuild、新增实体时 `add`、每日定时 rebuild（`BloomFilterRebuildScheduler`）
- **运维**：`GET/POST /admin/bloom/*`（ADMIN）；健康检查 `bloomFilterHealth`；Prometheus 指标 `hmdp.bloom.reject` / `false_positive` / `rebuild`
- **删除策略**：标准 Bloom 不支持删元素；删除后依赖 DB 兜底 + 定时 rebuild 收敛

## 4. 秒杀链路

1. 限流（全局 + 用户级）
2. Lua 脚本预扣 Redis 库存 + 去重
3. XADD 写入 `stream.orders`
4. 后台消费者异步落库（Redisson 锁 + 幂等 + 乐观锁）
5. Pending 重试超过 3 次转入 `stream.orders:dlq`
6. 客户端轮询 `GET /voucher-order/{orderId}` 查单

## 5. UV 统计（HyperLogLog）

- 店铺详情 / 笔记详情访问时 `PFADD shop:uv:{id}` / `blog:uv:{id}`
- 响应体附带 `uv` 字段（`PFCOUNT` 近似值）
- 访客标识：登录用户 `u:{userId}`，匿名 `ip:{remoteAddr}`

## 6. 可观测性

- **Knife4j**：`/doc.html`
- **Actuator**：`/actuator/health`、`/actuator/prometheus`
- **自定义指标**：`hmdp.seckill.success` / `hmdp.seckill.fail`

## 7. 相对原版改进清单

- [x] JWT + Redis 混合认证，支持服务端登出
- [x] 秒杀全链路接通（库存预热、Stream 消费、幂等落库、DLQ）
- [x] 缓存四件套落地（穿透/击穿/雪崩/预热）
- [x] Refresh Token 双 Token（Access 15min + Refresh 7d 轮换）
- [x] Blog 二级评论（parentId 回复 + 前端嵌套展示）
- [x] RBAC 角色鉴权 + 写接口保护
- [x] 验证码/秒杀分层限流
- [x] Bloom Filter 防穿透
- [x] HyperLogLog 店铺/笔记 UV 统计
- [x] 秒杀订单查询 API + 用户券唯一索引
- [x] Bean Validation + 统一异常
- [x] Knife4j + Actuator + Prometheus 指标
- [x] Docker Compose 一键中间件 + **后端 Dockerfile**
- [x] 首页商户搜索、资料编辑、秒杀订单轮询、普通券领取
- [x] 消息通知中心（点赞/评论/关注/秒杀）
- [x] 商户轻量面板、笔记编辑/删除
- [x] 模拟支付 + 15 分钟未支付自动取消
- [x] SmsSender 可插拔短信、TraceId 日志、Prometheus 登录指标
- [x] GitHub Actions CI
