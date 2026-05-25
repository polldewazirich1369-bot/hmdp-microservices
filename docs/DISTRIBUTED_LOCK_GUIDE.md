# 分布式锁企业级实践指南

## 1. 架构

统一锁能力集中在 `hmdp-common` 的 `com.hmdp.lock` 包：

| 组件 | 说明 |
|------|------|
| `DistributedLockTemplate` | 模板 API：`execute` / `run` / `tryRun`，统一租约、释放、指标 |
| `LockType` | 八种锁类型枚举 |
| `SimpleRedisLock` | SETNX + Lua 原子释放 |
| `RedLockClientFactory` | 三 Redis 节点真 RedLock |
| `@DistributedLock` | 声明式 AOP 加锁 |
| `LockMetrics` | Micrometer：`hmdp.lock.acquire`、`hmdp.lock.hold.time` |

配置前缀：`hmdp.lock.*`（见各服务 `application.yml`）。

---

## 2. 八种锁与业务场景

| 锁类型 | Redisson API | 业务场景 | 代码位置 |
|--------|--------------|----------|----------|
| **SIMPLE** | SETNX + Lua | 缓存互斥重建 | `CacheClient.queryWithMutex` / 逻辑过期重建 |
| **REENTRANT** | `RLock` | MQ 消费落库一人一单 | `VoucherOrderServiceImpl.processOrderWithLock` |
| **FAIR** | `RFairLock` | Bloom 定时 rebuild 防饥饿 | `BloomFilterManager.rebuild` + `@DistributedLock` 调度 |
| **READ/WRITE** | `RReadWriteLock` | 店铺读多写少 | `ShopServiceImpl` 查询读锁 / 更新写锁 |
| **SEMAPHORE** | `RSemaphore` | 秒杀全局并发上限 | `VoucherOrderServiceImpl.seckillVoucher` |
| **COUNT_DOWN** | `RCountDownLatch` | 启动预热完成再 Ready | `CacheWarmupRunner` + `WarmupReadinessIndicator` |
| **MULTI** | `RMultiLock` | 下单同时锁 user + voucher | `VoucherOrderServiceImpl.createVoucherOrder` |
| **RED_LOCK** | `RedissonRedLock` | 签到 7 天发积分幂等 | `UserServiceImpl.tryGrantSignReward` |

---

## 3. RedLock 三节点部署

`docker-compose.yml` / `docker-compose.micro.yml` 提供三个独立 Redis：

| 容器 | 端口 | 用途 |
|------|------|------|
| redis / hmdp-redis-micro | 16379 | 主数据、Spring Data、普通 RLock |
| redis-2 | 16380 | RedLock 节点 |
| redis-3 | 16381 | RedLock 节点 |

```yaml
hmdp:
  lock:
    redlock:
      enabled: true
      password: 123456
      nodes:
        - redis://127.0.0.1:16379
        - redis://127.0.0.1:16380
        - redis://127.0.0.1:16381
```

RedLock 仅用于**少数强一致路径**（如积分奖励），避免所有锁走三节点影响性能。

---

## 4. 使用示例

### 模板 API

```java
@Resource
private DistributedLockTemplate lockTemplate;

lockTemplate.run(LockRequest.reentrant("lock:order:user:" + userId), () -> {
    // 业务逻辑
});

Shop shop = lockTemplate.execute(LockRequest.read("lock:shop:rw:" + id), () -> loadShop(id));
```

### 声明式

```java
@DistributedLock(type = LockType.FAIR, key = "'bloom:rebuild:scheduled'", waitTimeMs = 0)
@Scheduled(cron = "${hmdp.bloom.rebuild-cron}")
public void scheduledRebuild() { ... }
```

### SimpleRedisLock（缓存互斥）

`CacheClient` 通过 `SimpleRedisLockFactory` 获取锁，释放走 `lock/unlock.lua` 校验 threadId。

---

## 5. 时序：秒杀全链路

```mermaid
sequenceDiagram
    participant Client
    participant Voucher as voucher_service
    participant Redis
    participant MQ as RocketMQ
    participant Consumer

    Client->>Voucher: seckillVoucher
    Voucher->>Redis: Semaphore.tryAcquire
    Voucher->>Redis: Lua 扣库存
    Voucher->>MQ: OrderCreatedEvent
    Voucher->>Redis: Semaphore.release
    MQ->>Consumer: onMessage
    Consumer->>Voucher: processOrderWithLock
    Voucher->>Redis: RLock 可重入 user
    Voucher->>Redis: MultiLock user+voucher
    Voucher->>Voucher: 本地事务落库
```

---

## 6. 监控

Prometheus 指标（需 `management.endpoints.web.exposure.include=prometheus`）：

- `hmdp_lock_acquire_total{type,result}`
- `hmdp_lock_hold_time_seconds{type}`

---

## 7. 面试要点

1. **为什么 SimpleRedisLock 要用 Lua 释放？** 防止误删其他线程的锁，保证 compare-and-del 原子性。
2. **看门狗**：`leaseTimeMs=-1` 时 Redisson 自动续期，防止业务未完成锁过期。
3. **公平锁 vs 非公平**：定时 rebuild 用公平锁避免多实例长期抢不到锁。
4. **RedLock 争议**：本项目的三节点 Docker 用于演示；生产需独立 Master、时钟同步，且 RedLock 仍无法保证 CP 与业务原子性，强一致写库仍靠 DB 事务 + 幂等。
5. **MultiLock 与 RedLock 区别**：MultiLock 是单 Redis 多 key 联锁；RedLock 是多 Redis 实例对同一 key 加锁。

---

## 8. 相关文件

- [`hmdp-common/.../lock/`](../hmdp-common/src/main/java/com/hmdp/lock/)
- [`CacheClient`](../hmdp-common/src/main/java/com/hmdp/utils/CacheClient.java)
- [`RedisConstants`](../hmdp-common/src/main/java/com/hmdp/utils/RedisConstants.java)
- [`docker-compose.micro.yml`](../docker-compose.micro.yml)
