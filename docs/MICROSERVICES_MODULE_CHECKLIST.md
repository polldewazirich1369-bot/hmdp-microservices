# 微服务模块源码学习清单

> 对标 [项目组件学习清单.md](../项目组件学习清单.md)（单体版），本清单面向 **微服务默认部署**。  
> 勾选方式：`- [ ]` → `- [x]` 表示已吃透。

**入口**：[MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md)

---

## 进度

| 模块 | 状态 |
|------|------|
| 00 公共与契约 | 0 / 2 |
| 01 Gateway | 0 / 1 |
| 02 user-service | 0 / 1 |
| 03 shop-service | 0 / 1 |
| 04 voucher-service | 0 / 1 |
| 05 social-service | 0 / 1 |
| 06 search-service | 0 / 1 |
| 07 脚本与测试 | 0 / 1 |

---

## 模块 00：hmdp-common + hmdp-api

- [ ] **模块 00：公共与契约**

### hmdp-common（必读）

| 主题 | 文件 |
|------|------|
| 统一响应 | `hmdp-common/.../dto/Result.java` |
| JWT | `.../utils/JwtUtil.java`、`.../config/JwtProperties.java` |
| Gateway Header | `.../constant/GatewayHeaders.java` |
| 下游用户上下文 | `.../filter/UserContextFilter.java` |
| TraceId | `.../config/TraceIdFilter.java` |
| RBAC 注解 | `.../annotation/RequireRole.java`、`.../enums/UserRole.java` |
| UserHolder | `.../utils/UserHolder.java` |
| 缓存工具 | `.../utils/CacheClient.java` |
| Redis 常量 | `.../utils/RedisConstants.java` |
| 分布式锁框架 | `.../lock/DistributedLockTemplate.java` |
| 锁自动配置 | `.../lock/config/HmdpLockAutoConfiguration.java` |
| 全局异常 | `.../config/WebExceptionAdvice.java` |

### hmdp-api（必读）

| 主题 | 文件 |
|------|------|
| Feign 用户 | `hmdp-api/.../client/UserFeignClient.java` |
| Feign 店铺 | `.../client/ShopFeignClient.java` |
| Feign 笔记 | `.../client/BlogFeignClient.java` |
| Fallback | `.../fallback/*FeignFallbackFactory.java` |
| MQ Topic | `.../constant/MqTopics.java` |
| 订单事件 | `.../event/OrderCreatedEvent.java` |
| 通知事件 | `.../event/NotifyEvent.java` |

---

## 模块 01：hmdp-gateway（9000）

- [ ] **模块 01：Gateway**

| 主题 | 文件 |
|------|------|
| 启动与扫描范围 | `hmdp-gateway/.../GatewayApplication.java` |
| 路由配置 | `hmdp-gateway/src/main/resources/application.yml` |
| 鉴权过滤器 | `.../filter/GatewayAuthGlobalFilter.java` |
| 白名单 | `.../filter/GatewayPublicPathMatcher.java` |
| TraceId | `.../filter/TraceIdGlobalFilter.java` |
| Sentinel 路由规则 | `.../config/GatewaySentinelConfig.java` |

**专题**：[MICROSERVICES_AUTH.md](./MICROSERVICES_AUTH.md)

---

## 模块 02：hmdp-user-service（8081）

- [ ] **模块 02：用户域**

| 主题 | 文件 |
|------|------|
| 用户 API | `hmdp-user-service/.../controller/UserController.java` |
| 上传 | `.../controller/UploadController.java` |
| Internal Feign | `.../controller/InternalUserController.java` |
| 登录/签到 | `.../service/impl/UserServiceImpl.java` |
| Token 签发 | `.../service/AuthTokenService.java` |
| MVC / RBAC | `.../config/MvcConfig.java` |
| 数据源 | `src/main/resources/application-dev.yaml` → `hmdp_user` |

**集成测试**：`hmdp-user-service/.../MicroservicesIntegrationTest.java`

---

## 模块 03：hmdp-shop-service（8082）

- [ ] **模块 03：店铺域**

| 主题 | 文件 |
|------|------|
| 店铺 API | `hmdp-shop-service/.../controller/ShopController.java` |
| 类型 | `.../controller/ShopTypeController.java` |
| Bloom 运维 | `.../controller/BloomFilterAdminController.java` |
| Internal 搜索 | `.../controller/InternalShopController.java` |
| 店铺业务/缓存 | `.../service/impl/ShopServiceImpl.java` |
| Bloom | `.../bloom/BloomFilterManager.java` |
| 预热 | `.../config/CacheWarmupRunner.java`（如有） |

**专题**：[BLOOM_FILTER_GUIDE.md](./BLOOM_FILTER_GUIDE.md)

---

## 模块 04：hmdp-voucher-service（8083）

- [ ] **模块 04：交易域（券/订单/秒杀）**

| 主题 | 文件 |
|------|------|
| 券 API | `hmdp-voucher-service/.../controller/VoucherController.java` |
| 订单/秒杀 API | `.../controller/VoucherOrderController.java` |
| 秒杀入口 | `.../service/impl/VoucherOrderServiceImpl.java` |
| 领券/建秒杀券 | `.../service/impl/VoucherServiceImpl.java` |
| Lua | `src/main/resources/seckill-mq.lua` |
| MQ 生产/消费 | `.../mq/OrderMqProducer.java`、`OrderCreatedConsumer.java`、`NotifyMqProducer.java` |
| Sentinel | `.../config/SeckillSentinelConfig.java` |
| Bloom | `.../bloom/BloomFilterManager.java` |

**专题**：[MICROSERVICES_SECKILL.md](./MICROSERVICES_SECKILL.md)

---

## 模块 05：hmdp-social-service（8084）

- [ ] **模块 05：社交域**

| 主题 | 文件 |
|------|------|
| 笔记 | `hmdp-social-service/.../controller/BlogController.java` |
| 评论 | `.../controller/BlogCommentsController.java` |
| 关注 | `.../controller/FollowController.java` |
| 通知 | `.../controller/NotifyController.java` |
| Internal 搜索 | `.../controller/InternalBlogController.java` |
| Feign 用户补全 | `.../remote/UserRemoteHelper.java` |
| MQ 通知消费 | `.../mq/NotifyEventConsumer.java` |
| 笔记/Feed 业务 | `.../service/impl/BlogServiceImpl.java` |

---

## 模块 06：hmdp-search-service（8085）

- [ ] **模块 06：Search BFF**

| 主题 | 文件 |
|------|------|
| 搜索 API | `hmdp-search-service/.../controller/SearchController.java` |
| Feign 聚合 | `.../service/impl/SearchServiceImpl.java` |
| 无 DB 配置 | `src/main/resources/application.yml`（排除 DataSource） |
| 启动类 Feign | `SearchServiceApplication.java` |

**专题**：[MICROSERVICES_DATA_FEIGN.md](./MICROSERVICES_DATA_FEIGN.md)

---

## 模块 07：脚本、Docker、前端

- [ ] **模块 07：工程与验收**

| 主题 | 文件 |
|------|------|
| 中间件 | `docker-compose.micro.yml` |
| MQ Broker | `rocketmq/broker.conf` |
| 分库 SQL | `sql/micro/00_create_databases.sql`、`seed_from_monolith.sql` |
| 启动脚本 | `scripts/start-micro-services.ps1` |
| Gateway HTTP | `scripts/lib/gateway-http.ps1` |
| 冒烟 E2E | `scripts/http-smoke-micro.ps1` |
| 全量验收 | `scripts/verify-micro-full.ps1` |
| Nginx 前端 | `nginx-1.18.0/html/hmdp/`、`nginx-1.18.0/conf/nginx.conf` |

---

## 建议学习顺序

```
00 common/api → 01 gateway → 02 user → 03 shop → 04 voucher → 05 social → 06 search → 07 脚本
```

与 [MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md) 三阶段路径一致。

---

## Legacy 对照

同名业务可 diff 单体 `hm-dianping` 下对应 `*ServiceImpl.java`，见 [MICROSERVICES_VS_MONOLITH.md](./MICROSERVICES_VS_MONOLITH.md)。
