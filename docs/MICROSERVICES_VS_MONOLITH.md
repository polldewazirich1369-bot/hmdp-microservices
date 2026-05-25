# 单体 vs 微服务对照表

> **阅读时间**：约 15 分钟  
> **用途**：面试「为什么拆」「拆完代价是什么」；学习时避免混淆两套部署。

---

## 1. 总览对照

| 维度 | 单体 `hm-dianping` | 微服务（默认） |
|------|-------------------|----------------|
| **状态** | deprecated，迁移对照 | 默认部署 |
| **入口** | Nginx `/api` → **8081** 直连 | Nginx `/api` → **Gateway 9000** |
| **进程数** | 1 个 Spring Boot | 6 个 jar + 中间件 |
| **服务发现** | 无 | Nacos 8848 |
| **API 网关** | 无（Nginx 反代） | Spring Cloud Gateway |
| **鉴权** | Interceptor 链验 JWT | Gateway 验 JWT + Header 透传 |
| **远程调用** | 本地方法 | OpenFeign（3 条链路） |
| **秒杀异步** | Redis Stream | RocketMQ |
| **跨服务通知** | 同进程 NotifyService | MQ → social-service |
| **数据库** | 单库 `hmdp` | 四库 `hmdp_user/shop/voucher/social` |
| **搜索** | 同库 SQL LIKE | search BFF + Feign 聚合 |
| **限流** | 接口级 RateLimiter | Gateway Sentinel + 资源 @SentinelResource |
| **启动** | `mvn spring-boot:run` 一个 | `start-micro-services.ps1` |
| **文档** | [ARCHITECTURE.md](../ARCHITECTURE.md) | [MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md) |

---

## 2. 鉴权链路对照

```mermaid
flowchart TB
    subgraph monolith [Monolith_8081]
        M1[RefreshTokenInterceptor]
        M2[LoginInterceptor]
        M3[RoleInterceptor]
        M1 --> M2 --> M3 --> MC[Controller]
    end

    subgraph micro [Microservices]
        GW[GatewayAuthGlobalFilter]
        UC[UserContextFilter]
        RB[RoleInterceptor]
        GW --> UC --> RB --> BC[Controller]
    end
```

| 步骤 | 单体 | 微服务 |
|------|------|--------|
| 验 JWT + Redis | RefreshTokenInterceptor | GatewayAuthGlobalFilter |
| 401 未登录 | LoginInterceptor | Gateway 直接 401 |
| UserHolder | Interceptor | UserContextFilter 读 Header |
| RBAC | RoleInterceptor | 各服务 RoleInterceptor |

Token 签发与 Redis key **设计一致**，便于迁移。

---

## 3. 秒杀链路对照

| 步骤 | 单体 | 微服务 |
|------|------|--------|
| Lua 扣库存 | seckill.lua / 类似 | seckill-mq.lua |
| 异步通道 | XADD stream.orders | RocketMQ hmdp-order-created |
| 消费者 | 同应用 @Scheduled / Stream | OrderCreatedConsumer |
| 落库 | tb_voucher_order in hmdp | tb_voucher_order in hmdp_voucher |
| 通知 | 本地 NotifyService | MQ hmdp-notify-event → social |
| 查单 | GET /voucher-order/{id} | 同路径经 Gateway |

---

## 4. 代码位置对照（同名业务）

| 能力 | 单体路径 | 微服务路径 |
|------|----------|------------|
| 用户登录 | hm-dianping/.../UserServiceImpl | hmdp-user-service/.../UserServiceImpl |
| 店铺缓存 | hm-dianping/.../ShopServiceImpl | hmdp-shop-service/.../ShopServiceImpl |
| 秒杀 | hm-dianping/.../VoucherOrderServiceImpl | hmdp-voucher-service/.../VoucherOrderServiceImpl |
| 笔记 | hm-dianping/.../BlogServiceImpl | hmdp-social-service/.../BlogServiceImpl |
| JWT 工具 | hm-dianping/.../JwtUtil | hmdp-common/.../JwtUtil |
| Bloom | hm-dianping/.../BloomFilterManager | 各服务 bloom/ 包（逻辑复刻） |

读单体代码理解业务，读微服务代码理解 **拆分与中间件**。

---

## 5. 拆分收益与代价

### 收益（面试说）

- 按域独立开发、部署、扩容（如 voucher 秒杀高峰单独加实例）
- 技术栈可差异化（search 将来换 ES）
- 故障隔离（social 挂了不影响 shop 读）
- 对齐 Spring Cloud 生态（Nacos/Gateway/Sentinel/MQ）

### 代价（面试必须提）

- 运维复杂度：6 服务 + Nacos + MQ + Redis×3 + MySQL
- 分布式调试难：需 TraceId、统一日志目录 `logs/micro`
- 数据一致性：最终一致，无 Seata
- 网络开销：Feign 调用 latency
- 重复配置：jwt、redis 各服务一份

---

## 6. 何时用哪套

| 场景 | 建议 |
|------|------|
| 简历 / 面试 | **微服务**为主，单体作「演进前版本」 |
| 本地快速改业务逻辑 | 单体启动快，但已 deprecated |
| 自动化回归 | `verify-micro-full.ps1`、`http-smoke-micro.ps1` |
| 对照学习 | 同名 ServiceImpl diff |

---

## 7. 相关文档

- [MICROSERVICES_INTERVIEW_QA.md](./MICROSERVICES_INTERVIEW_QA.md)
- [MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md)
