# hmdp 微服务架构速览

> **阅读时间**：约 20 分钟  
> **定位**：架构提纲；深读请从 [MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md) 进入专题系列。

---

## 1. 请求全链路

```mermaid
flowchart LR
    Browser[Browser]
    Nginx[Nginx_8080]
    Gateway[Gateway_9000]
    Nacos[Nacos_8848]
    User[user_8081]
    Shop[shop_8082]
    Voucher[voucher_8083]
    Social[social_8084]
    Search[search_8085]
    MySQL[(MySQL_3307)]
    Redis[(Redis_16379-81)]
    MQ[RocketMQ]

    Browser --> Nginx
    Nginx -->|"/api/*"| Gateway
    Gateway --> Nacos
    Gateway --> User
    Gateway --> Shop
    Gateway --> Voucher
    Gateway --> Social
    Gateway --> Search
    User --> MySQL
    Shop --> MySQL
    Voucher --> MySQL
    Social --> MySQL
    User --> Redis
    Gateway --> Redis
    Voucher --> Redis
    Voucher --> MQ
    Social --> MQ
    Search -->|Feign| Shop
    Search -->|Feign| Social
    Social -->|Feign| User
```

**文字版**：`Browser → Nginx:8080 → Gateway:9000 → lb://服务名 → 业务 Controller → MySQL/Redis/(Feign)/RocketMQ`

---

## 2. 服务职责与端口

| 服务 | 端口 | 职责 |
|------|------|------|
| hmdp-gateway | 9000 | 路由、JWT 鉴权、Sentinel 入口限流 |
| hmdp-user-service | 8081 | 用户登录/刷新/签到、资料、上传 |
| hmdp-shop-service | 8082 | 店铺/类型/GEO、缓存预热、Bloom(SHOP)、Bloom 运维 |
| hmdp-voucher-service | 8083 | 优惠券/秒杀/订单、RocketMQ 异步落库 |
| hmdp-social-service | 8084 | 笔记/关注/评论/通知、Bloom(BLOG) |
| hmdp-search-service | 8085 | BFF 搜索聚合（**无 DB**） |

**共享模块**：

- `hmdp-common` — JWT、Filter、分布式锁、CacheClient、统一 Result/DTO
- `hmdp-api` — Feign 契约、MQ Topic、跨服务事件 DTO

**Legacy**：`hm-dianping` 单体（8081）已 deprecated，仅作迁移对照。

---

## 3. Gateway 路由表

配置见 `hmdp-gateway/src/main/resources/application.yml`：

| Route ID | 目标 | Path 前缀 |
|----------|------|-----------|
| user-service | `lb://hmdp-user-service` | `/user/**`, `/upload/**` |
| shop-service | `lb://hmdp-shop-service` | `/shop/**`, `/shop-type/**`, `/admin/bloom/**` |
| voucher-service | `lb://hmdp-voucher-service` | `/voucher/**`, `/voucher-order/**` |
| social-service | `lb://hmdp-social-service` | `/blog/**`, `/blog-comments/**`, `/follow/**`, `/notify/**` |
| search-service | `lb://hmdp-search-service` | `/search/**` |

Gateway 使用 **Reactive Netty**（`spring.main.web-application-type: reactive`），通过 Nacos 做客户端负载均衡。

---

## 4. 鉴权与下游协作（摘要）

- **Gateway**：`GatewayAuthGlobalFilter` 解析 JWT → 查 Redis 会话 → 注入 `X-User-Id` 等 Header。
- **下游**：`UserContextFilter` 恢复 `UserHolder`；`RoleInterceptor` 执行 `@RequireRole` RBAC。
- **公开路径**：与原单体白名单对齐（店铺/券/笔记公开读、登录/验证码、`/search/**` 等）。

详见 [MICROSERVICES_AUTH.md](./MICROSERVICES_AUTH.md)。

---

## 5. Feign 与 RocketMQ（摘要）

### Feign

| 调用方 | 被调方 | 场景 |
|--------|--------|------|
| social-service | user-service | 笔记/粉丝列表补全用户 |
| search-service | shop-service | 店铺名搜索 |
| search-service | social-service | 笔记搜索 |

契约：`hmdp-api` 中 `UserFeignClient`、`ShopFeignClient`、`BlogFeignClient` + FallbackFactory。

### RocketMQ Topic

| Topic | 生产者 | 消费者 | 说明 |
|-------|--------|--------|------|
| `hmdp-order-created` | voucher-service | voucher-service | Lua 成功后异步落库 |
| `hmdp-notify-event` | voucher-service | social-service | 秒杀等业务通知 |

详见 [MICROSERVICES_DATA_FEIGN.md](./MICROSERVICES_DATA_FEIGN.md)、[MICROSERVICES_SECKILL.md](./MICROSERVICES_SECKILL.md)。

---

## 6. 数据库拆分

| 库名 | 服务 | 主要表 |
|------|------|--------|
| `hmdp_user` | user-service | tb_user, tb_user_info, tb_sign |
| `hmdp_shop` | shop-service | tb_shop, tb_shop_type |
| `hmdp_voucher` | voucher-service | tb_voucher, tb_seckill_voucher, tb_voucher_order |
| `hmdp_social` | social-service | tb_blog, tb_blog_comments, tb_follow, tb_notify |

- 建库：`sql/micro/00_create_databases.sql`
- 从单体迁移：`sql/micro/seed_from_monolith.sql`（源库 Docker 初始化的 `hmdp`）
- **跨库无外键**，引用 ID 由应用层维护

---

## 7. Sentinel 限流

- **Gateway**：`GatewaySentinelConfig` — user/shop/social 800 QPS，voucher 500，search 300（按 routeId）。
- **voucher-service**：`@SentinelResource("seckillVoucher")` 秒杀 QPS 200。
- **Feign Fallback**：user 不可用时昵称等字段降级。

Dashboard：`http://127.0.0.1:8858`

---

## 8. 关键设计决策

| 决策 | 选择 | 原因 |
|------|------|------|
| 分布式事务 | **不用 Seata**，本地事务 + MQ 最终一致 | 秒杀场景可接受短暂不一致；降低运维与性能开销 |
| 秒杀异步 | **RocketMQ** 替代 Redis Stream | 跨服务解耦、独立扩缩容、消费组可水平扩展 |
| 认证 | **收敛到 Gateway** | 下游无状态，统一验签；服务只读 Header 做 RBAC |
| 搜索 | **独立 search BFF**，无 DB | 聚合 Feign 结果，后续可换 ES 而不动各域服务 |
| 服务拆分 | **5 个业务服务 + Gateway** | 按 DDD 限界上下文：用户/店铺/交易/社交/查询 |

---

## 9. 分布式锁（摘要）

企业级锁框架在 `hmdp-common`（`DistributedLockTemplate` + RedLock 三 Redis 节点）。

| 场景 | 锁类型 |
|------|--------|
| 缓存重建 | SIMPLE |
| 订单 MQ 消费 | REENTRANT + MULTI |
| 秒杀入口 | SEMAPHORE |
| 店铺读写 | READ/WRITE |
| Bloom rebuild | FAIR |
| 签到奖励 | RED_LOCK |

详见 [DISTRIBUTED_LOCK_GUIDE.md](./DISTRIBUTED_LOCK_GUIDE.md)。本地需启动三个 Redis：`docker compose -f docker-compose.micro.yml up -d redis redis-2 redis-3`

---

## 10. 本地启动

```bash
# 1. 基础设施
docker compose -f docker-compose.micro.yml up -d

# 2. 编译
mvn clean package -DskipTests

# 3. 启动微服务 + Gateway（Nacos 就绪后）
powershell -ExecutionPolicy Bypass -File scripts/start-micro-services.ps1

# 4. 前端 Nginx（/api → Gateway:9000）
cd nginx-1.18.0 && nginx.exe
```

**API 文档**：各服务独立 Knife4j — `http://localhost:8081/doc.html` … `8085/doc.html`（Gateway 未聚合 Knife4j）。

**自动化验收**：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/verify-micro-full.ps1 -SkipDocker -SkipBuild
```

---

## 11. 专题文档索引

| 主题 | 文档 |
|------|------|
| 学习路径 / 面试脚本 | [MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md) |
| 鉴权 | [MICROSERVICES_AUTH.md](./MICROSERVICES_AUTH.md) |
| 秒杀 + MQ | [MICROSERVICES_SECKILL.md](./MICROSERVICES_SECKILL.md) |
| 分库 + Feign | [MICROSERVICES_DATA_FEIGN.md](./MICROSERVICES_DATA_FEIGN.md) |
| 单体对照 | [MICROSERVICES_VS_MONOLITH.md](./MICROSERVICES_VS_MONOLITH.md) |
| 面试题集 | [MICROSERVICES_INTERVIEW_QA.md](./MICROSERVICES_INTERVIEW_QA.md) |
| 源码清单 | [MICROSERVICES_MODULE_CHECKLIST.md](./MICROSERVICES_MODULE_CHECKLIST.md) |

---

## 12. Roadmap

- Elasticsearch 全文搜索（替代 Feign 内存聚合）
- Internal API 鉴权（Internal Token / mTLS）
- K8s Helm 部署
- Seata（当前刻意不引入，见第 8 节）
