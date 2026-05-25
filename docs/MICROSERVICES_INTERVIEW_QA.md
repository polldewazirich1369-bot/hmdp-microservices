# 微服务面试题集

> **阅读时间**：分多次，每题 30 秒 ~ 2 分钟口述  
> **用法**：先 **30 秒版** 练流畅，再展开 **2 分钟版** 加代码与 trade-off

---

## 一、架构与拆分

### Q1. 为什么拆成 5 个业务服务 + Gateway？

**30 秒**：按 DDD 限界上下文拆——用户、店铺、交易（券/订单）、社交、搜索 BFF；Gateway 只做基础设施，不放业务。

**2 分钟**：用户域变更频繁（登录、签到）；店铺读多写少可独立扩容；券/秒杀是流量高峰；社交与交易解耦；search 聚合查询。Gateway 统一鉴权限流。拆完可用 Nacos 按域扩实例。

**关联**：[MICROSERVICES.md](./MICROSERVICES.md)、[MICROSERVICES_VS_MONOLITH.md](./MICROSERVICES_VS_MONOLITH.md)

---

### Q2. Gateway 和 BFF（search-service）区别？

**30 秒**：Gateway 管路由、鉴权、限流；search BFF 管业务聚合（Feign 调 shop/social），避免 Gateway 臃肿。

**2 分钟**：SCG 是基础设施层，不应写 Feign 编排；search 无 DB，专门做跨域读聚合，以后换 ES 只改这一服务。

**关联**：`SearchServiceImpl`、`application.yml` routes

---

### Q3. 为什么不用 Seata 做秒杀一致性？

**30 秒**：秒杀接受最终一致；Lua 保证库存原子扣减，MQ 异步落库；Seata 增加 RT 和运维成本，ROI 低。

**2 分钟**：2PC/TCC 适合强一致转账；秒杀要的是 **不超卖 + 削峰**，Redis 脚本 + 幂等消费足够。失败场景用补偿与对账。见 [MICROSERVICES_SECKILL.md](./MICROSERVICES_SECKILL.md)。

---

### Q4. 微服务拆分的代价是什么？

**30 秒**：运维复杂、排障难、Feign 延迟、配置重复、分布式一致性问题。

**2 分钟**：6 jar + Nacos + MQ + Redis 集群；需 TraceId、冒烟脚本；跨库无 FK；dev 连错库等坑。诚实说收益与代价才可信。

---

### Q5. CAP 视角怎么描述本项目？

**30 秒**：秒杀入口偏 AP——限流降级、快速失败；库存用 Redis 原子；订单最终一致落 MySQL。

**2 分钟**：分区容忍（多实例）+ 可用性优先；BASE 理论：基本可用、软状态、最终一致。

---

## 二、鉴权与安全

### Q6. JWT 为什么还要 Redis？

**30 秒**：JWT 无状态易泄露难吊销；Redis 存会话可登出、续期、踢人；双 Token 平衡安全与体验。

**关联**：[MICROSERVICES_AUTH.md](./MICROSERVICES_AUTH.md)

---

### Q7. 微服务谁验 JWT？

**30 秒**：只在 Gateway 验；下游信 Header 做 RBAC。

**2 分钟**：`GatewayAuthGlobalFilter` 查 jti → Redis → 注入 X-User-Id；`UserContextFilter` 填 UserHolder。减少重复验签。

---

### Q8. Refresh Token 如何防盗用？

**30 秒**：Refresh 只存 Redis 不发给业务 Header；轮换时删旧 accessJti；7 天 TTL。

---

### Q9. RBAC 怎么实现？

**30 秒**：`@RequireRole` + `RoleInterceptor` 读 UserHolder.role；USER/MERCHANT/ADMIN。

**2 分钟**：Gateway 透传 Role；写接口注解控制；商户只能管自己店铺（业务层再校验 ownerId）。

---

### Q10. Internal API 安全吗？

**30 秒**：当前内网 + Gateway 白名单，**生产需加固** Internal Token 或 mTLS。

**2 分钟**：诚实是加分项；Feign 走 Nacos 服务名，不应对公网暴露 internal 路径。

---

## 三、高并发与秒杀

### Q11. 秒杀如何防超卖？

**30 秒**：Redis Lua 原子判断库存、扣减、记录用户 Set 去重。

**关联**：`seckill-mq.lua`

---

### Q12. 为什么 Lua 后还要 MQ？

**30 秒**：同步路径要短；写 MySQL 慢，MQ 削峰异步落库。

---

### Q13. 为什么从 Redis Stream 换成 RocketMQ？

**30 秒**：Stream 适合单体内异步；跨服务、独立消费组、运维成熟用 MQ。

**关联**：[MICROSERVICES_VS_MONOLITH.md](./MICROSERVICES_VS_MONOLITH.md)

---

### Q14. 重复下单怎么防？

**30 秒**：Lua 里 Set 按 userId 去重；DB 侧 orderId 幂等；唯一索引 user+voucher（普通领券）。

---

### Q15. 限流有几层？

**30 秒**：Gateway 路由 QPS、Sentinel 秒杀资源、应用内全局限流 + 用户限流 + Semaphore。

---

### Q16. Lua 成功 MQ 失败怎么办？

**30 秒**：Redis 已扣库存，用户重试报重复；需补偿或人工重置；生产要监控与对账。

**关联**：[MICROSERVICES_SECKILL.md](./MICROSERVICES_SECKILL.md) 踩坑节

---

## 四、中间件

### Q17. Nacos 做什么？

**30 秒**：服务注册发现；Gateway `lb://hmdp-user-service` 从 Nacos 拉实例列表。

---

### Q18. Sentinel 和 Gateway 限流关系？

**30 秒**：Gateway 按 routeId 限入口流量；voucher 内 `@SentinelResource` 限热点方法；互补。

---

### Q19. RocketMQ 模型简述？

**30 秒**：NameServer 路由；Broker 存消息；Producer 发 Topic；Consumer Group 消费，支持重试。

---

### Q20. RedLock 为什么用三个 Redis？

**30 秒**：签到奖励等需更高可靠性；三节点 RedLock 降低单点锁误删风险。

**关联**：[DISTRIBUTED_LOCK_GUIDE.md](./DISTRIBUTED_LOCK_GUIDE.md)

---

### Q21. Feign 失败怎么办？

**30 秒**：FallbackFactory 返回降级数据，如默认昵称、空搜索列表，配合 Sentinel 熔断。

---

## 五、缓存与 Bloom

### Q22. 缓存穿透/击穿/雪崩怎么解决？

**30 秒**：穿透：Bloom + 空值；击穿：逻辑过期；雪崩：随机 TTL。实现于 `CacheClient`。

**关联**：[BLOOM_FILTER_GUIDE.md](./BLOOM_FILTER_GUIDE.md)

---

### Q23. Bloom 误判怎么办？

**30 秒**：不存在一定不存在；可能存在则查 DB 兜底；定时 rebuild 收敛。

---

### Q24. 秒杀前为什么先过 Bloom？

**30 秒**：假 voucherId 直接拒绝，保护 DB 与 Lua 路径。

---

## 六、分布式锁

### Q25. 八种锁分别用在哪？

**30 秒**：见锁指南表格——重建 SIMPLE、消费 REENTRANT、秒杀 SEMAPHORE、店铺 RW、Bloom FAIR、签到 RED_LOCK。

**关联**：[DISTRIBUTED_LOCK_GUIDE.md](./DISTRIBUTED_LOCK_GUIDE.md)

---

### Q26. 分布式锁和 Lua 区别？

**30 秒**：Lua 单 Redis 原子适合库存；锁适合跨步骤临界区如订单落库多表。

---

## 七、数据与 Feign

### Q27. 分库后如何做 join？

**30 秒**：不做跨库 join；应用层 Feign 补数据或前端多次请求；搜索用 BFF 聚合。

**关联**：[MICROSERVICES_DATA_FEIGN.md](./MICROSERVICES_DATA_FEIGN.md)

---

### Q28. search-service 为什么没有数据库？

**30 秒**：纯读聚合层，Feign 调两域；后续 ES 独立索引，不污染 shop/social 写模型。

---

### Q29. hmdp-api 模块作用？

**30 秒**：Feign 接口、MQ Topic、Event DTO 契约，避免服务循环依赖。

---

## 八、工程化与验证

### Q30. 如何证明微服务链路通？

**30 秒**：`http-smoke-micro.ps1` 22 项断言；`verify-micro-full.ps1` 编排 L1-L7；`MicroservicesIntegrationTest` JUnit。

---

### Q31. Gateway 为什么用 Reactive？

**30 秒**：SCG 基于 Netty，高并发 IO；不能加载 Servlet Filter，common 里组件要 `@ConditionalOnWebApplication(SERVLET)`。

---

### Q32. 本地 dev profile 有什么坑？

**30 秒**：曾连 legacy 库 `hmdp` 而非 `hmdp_voucher`，导致数据不一致；已改为分库 URL。

---

### Q33. 如何做压测？

**30 秒**：`docs/LOAD_TEST.md` + `scripts/seckill-load-test.ps1`；注意 Gateway 9000 基址。

---

### Q34. 简历上怎么写这个项目？

**30 秒**：Spring Cloud 微服务重构黑马点评；Gateway 鉴权、RocketMQ 秒杀、RedLock、Bloom、Sentinel、MySQL 分库；附 GitHub 与冒烟脚本。

---

### Q35. 如果让你继续演进？

**30 秒**：ES 搜索、Internal API 鉴权、K8s Helm、可观测性 OpenTelemetry、Seata 仅在有强一致需求时引入。

**关联**：[MICROSERVICES.md](./MICROSERVICES.md) Roadmap

---

## 附录：快速链接

| 主题 | 文档 |
|------|------|
| 学习路径 | [MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md) |
| 源码勾选 | [MICROSERVICES_MODULE_CHECKLIST.md](./MICROSERVICES_MODULE_CHECKLIST.md) |
| 单体对照 | [MICROSERVICES_VS_MONOLITH.md](./MICROSERVICES_VS_MONOLITH.md) |
