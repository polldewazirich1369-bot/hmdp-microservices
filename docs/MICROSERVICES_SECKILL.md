# 微服务秒杀与 RocketMQ 全链路

> **阅读时间**：约 45 分钟  
> **前置**：Redis Lua 基础、[BLOOM_FILTER_GUIDE.md](./BLOOM_FILTER_GUIDE.md)  
> **对比单体**：[ARCHITECTURE.md](../ARCHITECTURE.md) 第 4 节（Redis Stream 方案）

---

## 1. 链路总览

```mermaid
sequenceDiagram
    participant Client
    participant Gateway
    participant Voucher as voucher_service
    participant Redis
    participant MQ as RocketMQ
    participant Consumer as OrderCreatedConsumer
    participant Social as social_service

    Client->>Gateway: POST /voucher-order/seckill/id
    Gateway->>Voucher: forward + X-User-Id
    Voucher->>Voucher: Bloom + 限流 + Semaphore
    Voucher->>Redis: EVAL seckill-mq.lua
    Redis-->>Voucher: 0=成功 1=库存不足 2=重复
    Voucher->>MQ: hmdp-order-created
    Voucher-->>Client: orderId
    MQ->>Consumer: OrderCreatedEvent
    Consumer->>Consumer: processOrderWithLock 落库
    Consumer->>MQ: hmdp-notify-event
    MQ->>Social: NotifyEvent
    Social->>Social: tb_notify + Redis unread
```

**一句话**：同步路径只做 **Lua 原子扣库存 + 去重**，订单写库与通知 **异步 MQ**，保证入口低延迟。

---

## 2. 同步阶段：入口防护

代码入口：`VoucherOrderServiceImpl.seckillVoucher`（`hmdp-voucher-service`）

| 步骤 | 机制 | 失败返回 |
|------|------|----------|
| 1 | Bloom `VOUCHER` 域 | 优惠券不可用 |
| 2 | 全局限流 `rateLimitHelper` | 秒杀太火爆 |
| 3 | 用户级限流 | 操作太频繁 |
| 4 | Semaphore 并发控制 | 秒杀并发已满 |
| 5 | `redisIdWorker.nextId("order")` 预生成 orderId | — |
| 6 | Lua `seckill-mq.lua` | 库存不足 / 不能重复下单 |
| 7 | `OrderMqProducer.sendOrderCreated` | MQ 失败则整体失败（见踩坑） |
| 8 | 返回 `Result.ok(orderId)` | — |

Sentinel：`@SentinelResource("seckillVoucher")` 资源级 QPS（如 200），与 Gateway 路由限流 **互补** — 前者保护单接口，后者保护整域。

---

## 3. Lua 脚本 `seckill-mq.lua`

路径：`hmdp-voucher-service/src/main/resources/seckill-mq.lua`

```lua
-- ARGV[1]=voucherId  ARGV[2]=userId
local stockKey = 'seckill:stock:' .. voucherId
local orderKey = 'seckill:order:' .. voucherId

if(tonumber(redis.call('get', stockKey)) <= 0) then return 1 end
if(redis.call('sismember', orderKey, userId) == 1) then return 2 end
redis.call('incrby', stockKey, -1)
redis.call('sadd', orderKey, userId)
return 0
```

| 返回值 | 含义 |
|--------|------|
| 0 | 成功，已扣库存并记录用户 |
| 1 | 库存不足 |
| 2 | 用户已下单（Set 去重） |

**库存预热**：商户 `POST /voucher/seckill` 创建券时，`VoucherServiceImpl.addSeckillVoucher` 写入 `seckill:stock:{id}`。

---

## 4. 异步阶段：订单落库

### Topic：`hmdp-order-created`

- 常量：`hmdp-api/.../MqTopics.java`
- 生产者：`OrderMqProducer` → JSON 序列化 `OrderCreatedEvent`
- 消费者：`OrderCreatedConsumer`（voucher-service 本服务消费）

消费逻辑概要：

1. 解析 `orderId, userId, voucherId`
2. `processOrderWithLock` — 分布式锁（REENTRANT + MULTI）保证幂等
3. 插入 `tb_voucher_order`（库 `hmdp_voucher`）
4. 发送 `hmdp-notify-event`

**幂等**：以 `orderId` 为主键 INPUT 型，重复消费不会重复插入。

---

## 5. 通知阶段

### Topic：`hmdp-notify-event`

- 生产者：`NotifyMqProducer`（voucher-service）
- 消费者：`NotifyEventConsumer`（social-service）
- 写入 `tb_notify`（库 `hmdp_social`），更新 Redis `notify:unread:{userId}`

客户端轮询或进入页面：`GET /notify/unread`。

---

## 6. 与单体 Redis Stream 对比

| 维度 | 单体 hm-dianping | 微服务 |
|------|------------------|--------|
| 异步通道 | Redis Stream `stream.orders` | RocketMQ `hmdp-order-created` |
| 消费者位置 | 同进程 VoucherOrderServiceImpl | voucher-service 独立 Consumer |
| 跨服务通知 | 同库 `NotifyService` 直调 | MQ → social-service |
| 失败重试 | Stream Pending + DLQ | RocketMQ 重试（需关注死信） |
| 运维 | 仅 Redis | Namesrv + Broker |

**为何 interview 选 MQ**：跨服务边界清晰；秒杀与通知解耦；消费组可水平扩展；更适合简历「微服务中间件」叙事。

---

## 7. 一致性论述

本项目 **不引入 Seata**，秒杀采用：

1. **Lua 原子扣库存** — 同步路径强一致（Redis 单节点/集群内脚本原子）
2. **MQ 最终一致落库** — 允许毫秒~秒级延迟
3. **orderId 预生成 + 幂等消费** — 防重复订单
4. **客户端轮询** `GET /voucher-order/{orderId}` — 查单

**CAP 口述**：秒杀入口优先 **AP**（限流降级、快速失败）；订单与库存最终以 DB + Redis 对账为准。

---

## 8. 本地验证

```powershell
# 需全套 Docker + 微服务 + Gateway
powershell -ExecutionPolicy Bypass -File scripts/http-smoke-micro.ps1
```

脚本覆盖：商户建券 → 用户秒杀 → 等待 MQ 落库 → notify 未读 > 0。

集成测试：`MicroservicesIntegrationTest`（`MICRO_IT=true`）。

---

## 9. 踩坑与运维笔记

### 9.1 dev profile 连错库

各服务 `application-dev.yaml` 必须指向 **分库**（如 `hmdp_voucher`）。若仍连 legacy 单库 `hmdp`，会出现「MySQL 无订单但接口报已领取」等诡异现象。

### 9.2 RocketMQ Broker 宿主机访问

Docker 内 Broker 默认注册容器 IP，Java 进程在宿主机发消息会超时。  
解决：`rocketmq/broker.conf` 设置 `brokerIP1 = 127.0.0.1`，映射 10911/10909。

### 9.3 Lua 成功但 MQ 失败

Redis 已扣库存且 `seckill:order:{id}` 已有 userId，但 MQ 超时 → 用户重试报「重复下单」。  
冒烟脚本 `Reset-SeckillRedis` 会 DEL order Set 并重设 stock；生产需 **补偿事务** 或回滚 Lua（更复杂）。

### 9.4 领券 vs 秒杀

普通券 `POST /voucher/{id}/claim` 走 **同步写库**，与秒杀 MQ 链路不同；清理测试数据需删 **两个库** 的 `tb_voucher_order`（`hmdp` 与 `hmdp_voucher`）若曾混用 dev 配置。

---

## 10. 口述模板（2 分钟）

「秒杀入口在 voucher-service。先做 Bloom 和多层限流，再用 Lua 在 Redis 里原子扣库存并用 Set 防重复。同步只返回 orderId，然后发 RocketMQ。消费者在同服务内拿分布式锁幂等落库到 hmdp_voucher，再发通知 Topic 给 social 写消息。Gateway 和 Sentinel 做外层限流，Lua 保证库存不超卖，MQ 做削峰和跨服务解耦，整体是最终一致而不是强一致分布式事务。」

---

## 11. 相关文档

- 分布式锁消费场景：[DISTRIBUTED_LOCK_GUIDE.md](./DISTRIBUTED_LOCK_GUIDE.md)
- 分库表结构：[MICROSERVICES_DATA_FEIGN.md](./MICROSERVICES_DATA_FEIGN.md)
- 面试题：[MICROSERVICES_INTERVIEW_QA.md](./MICROSERVICES_INTERVIEW_QA.md)
