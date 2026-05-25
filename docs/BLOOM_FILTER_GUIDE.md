# 布隆过滤器企业级改造 — 学习 & 面试指南

本文档专门讲解 hmdp 项目中 **Bloom Filter（布隆过滤器）** 的设计思路、代码实现、解决的问题与面试应答。建议配合 [FEATURE_LEARNING_GUIDE.md](./FEATURE_LEARNING_GUIDE.md)、[ARCHITECTURE.md](../ARCHITECTURE.md) 一起阅读。

---

## 1. 一句话总结（面试开场）

> 我们在「按 ID 查详情」的高频读链路上，用 Redisson 布隆过滤器做**存在性预判**，在 Redis 缓存和 MySQL 之前挡掉**一定不存在**的恶意 ID，解决**缓存穿透**问题；并通过 `BloomFilterManager` 统一管理三域（店铺/笔记/优惠券）、支持启动重建、定时重建、监控与 ADMIN 运维，达到生产可用的可观测、可运维标准。

---

## 2. 解决了什么问题？

### 2.1 缓存穿透（Cache Penetration）

**场景**：攻击者或爬虫用大量**随机不存在的 id** 请求接口，例如：

```text
GET /shop/999999
GET /shop/888888
GET /blog/123456789
```

**没有 Bloom 时**：

```text
请求 → Redis 查不到 → MySQL 也查不到 → 每次无效请求都打穿 DB
```

即使有空值缓存（`cache:shop:{id} = ""`，TTL 2 分钟），第一次请求仍会打到 DB；高并发下 DB 压力依然很大。

**有 Bloom 时**：

```text
请求 → Bloom：id 一定不在集合里 → 直接返回「不存在」→ 不打 Redis、不打 DB
```

### 2.2 改造前项目的具体痛点

| 痛点 | 说明 |
|------|------|
| 逻辑分散 | Bloom 代码散落在 `ShopServiceImpl` 和 `CacheWarmupRunner`，难以复用 |
| 冷启动漏洞 | 旧代码 `if (bloomFilter.isExists() && !contains)` —— filter 未初始化时**完全不拦截** |
| 只覆盖店铺 | 笔记详情、领券/秒杀直打 DB，穿透风险更高 |
| 无运维能力 | 无法观测拦截量、无法手动/定时重建、删除后 id 长期「误判存在」 |
| 参数硬编码 | `tryInit(10000, 0.01)` 写死在代码里 |

---

## 3. 为什么用布隆过滤器？

### 3.1 它适合回答什么问题？

布隆过滤器**只回答一个问题**：

> **「这个 id 有没有可能存在于 DB？」**

| 返回值 | 含义 | 后续动作 |
|--------|------|----------|
| **一定不存在** | 100% 准确（无假阴性） | 直接拒绝，不打 DB |
| **可能存在** | 有极小概率误判（假阳性） | 继续走缓存 → DB |

### 3.2 和其他方案对比（面试高频）

| 方案 | 优点 | 缺点 | 适用 |
|------|------|------|------|
| **空值缓存** | 简单 | 每个恶意 id 首次仍打 DB；占用 Redis key | 必备，作为第二道防线 |
| **布隆过滤器** | 内存极小；O(k) 判断；一定不存在时零 DB | 不能删元素；有误判 | id 存在性预判 |
| **Redis Set 存全部 id** | 精确 | id 量大时内存爆炸（1 亿 id ≈ 数 GB） | 数据量小 |
| **接口限流** | 防刷 | 不区分合法/非法 id | 与 Bloom 互补 |
| **参数校验** | 简单 | 挡不住随机大 id | 基础防护 |

**结论**：Bloom 是「廉价门卫」，空值缓存 + DB 是「精确确认」，两者**叠加**才是完整穿透防护。

### 3.3 为什么不用 Counting Bloom？

| | 标准 Bloom（本项目） | Counting Bloom |
|--|---------------------|----------------|
| 删除 | 不支持，靠定时 rebuild | 支持 dec |
| 内存 | 小 | 约为标准 3~4 倍 |
| 复杂度 | 低 | 高 |
| 适合 | hmdp 规模、删除不频繁 | id 高频删改 |

本项目删除笔记/店铺后，允许短暂「误判存在」（多一次 DB 空查），用**每日 rebuild** 收敛，工程上更简单。

---

## 4. 整体架构

```mermaid
flowchart TB
    subgraph readPath [读路径]
        Req["GET /shop|blog|voucher/{id}"]
        Bloom["BloomFilterManager.mightContain"]
        Cache["Redis 缓存 / 逻辑过期"]
        DB["MySQL"]
        Req --> Bloom
        Bloom -->|一定不存在| Reject["直接返回失败"]
        Bloom -->|可能存在| Cache
        Cache --> DB
        DB -->|查无| FP["recordFalsePositive 指标"]
    end

    subgraph writePath [写路径]
        Save["saveShop / saveBlog / save Voucher"]
        Add["bloomFilterManager.add"]
        Save --> Add
    end

    subgraph ops [运维]
        Startup["CacheWarmupRunner.rebuildAll"]
        Cron["BloomFilterRebuildScheduler 每天3点"]
        Admin["POST /admin/bloom/rebuild/{domain}"]
        Startup --> Rebuild["rebuild: delete + tryInit + 全量add"]
        Cron --> Rebuild
        Admin --> Rebuild
    end
```

### 4.1 三域覆盖范围

| 域 | Redis Key | 读拦截点 | 写同步点 |
|----|-----------|----------|----------|
| SHOP | `shop:bloom` | `ShopServiceImpl.queryById` | `saveShop` |
| BLOG | `blog:bloom` | `queryBlogById`、`collectBlog` | `saveBlog` |
| VOUCHER | `voucher:bloom` | `claimVoucher`、`seckillVoucher` | `VoucherServiceImpl.save` |

**为什么选这三处？** 都是「公开或半公开 + 按 id 查详情 + 可能被扫 id」的读路径。搜索、Feed、GEO 列表查询**不适合** Bloom（不是单 id 存在性问题）。

---

## 5. 核心代码走读

### 5.1 配置层 — 可配置而非硬编码

[`BloomFilterProperties.java`](../hm-dianping/src/main/java/com/hmdp/config/BloomFilterProperties.java) + `application.yaml`：

```yaml
hmdp:
  bloom:
    fail-open: true                    # Redis 异常时是否放行
    rebuild-cron: "0 0 3 * * ?"        # 每天 3 点全量重建
    domains:
      shop:
        enabled: true
        redis-key: shop:bloom
        expected-insertions: 100000    # 预期元素数
        false-positive-probability: 0.01  # 误判率 1%
```

**两个关键参数**：

- `expected-insertions`：预估会写入多少个 id，决定位数组大小
- `false-positive-probability`：可接受的误判率，越小位数组越大

**经验**：`expected-insertions` 取 DB 行数 × 1.5，留 growth 空间；超过预期会导致实际误判率升高。

### 5.2 统一管理 — BloomFilterManager

核心类：[`BloomFilterManager.java`](../hm-dianping/src/main/java/com/hmdp/bloom/BloomFilterManager.java)

#### mightContain — 读拦截入口

```java
public boolean mightContain(BloomFilterDomain domain, Long id) {
    // 1. 未启用 → 不拦截
    // 2. filter 不存在 → ensureInitialized 懒加载
    // 3. 仍不存在 → fail-open 放行（生产推荐，避免 Redis 故障拖垮业务）
    // 4. !contains(id) → reject 计数 + 返回 false
    // 5. 异常 → fail-open
}
```

**设计要点**：

- **fail-open（默认 true）**：Redis 挂了时宁可多查 DB，也不能让全部读请求失败 —— 这是生产系统的**降级策略**
- **懒初始化**：首次访问时 `ensureInitialized`，双重检查 + Redisson 分布式锁 `bloom:init:{domain}`，避免并发重复 init

#### add — 写同步

新增店铺/笔记/券时，DB 写入成功后立即 `add`，保证新 id 立刻可被「可能存在」。

#### rebuild — 全量重建

```java
// delete 旧 filter → tryInit → 从 DB 分批 load id → add
// 分布式锁 bloom:rebuild:{domain}，tryLock 防并发重建
// 分批 BATCH_SIZE=1000，避免启动长时间阻塞
```

**触发时机**：

1. 应用启动 — `CacheWarmupRunner.rebuildAll()`
2. 定时任务 — `BloomFilterRebuildScheduler`（cron 可配）
3. 手动运维 — `POST /admin/bloom/rebuild/{domain}`

**为什么需要 rebuild？** 标准 Bloom **不能 delete 单个 id**。删除笔记/店铺后，id 仍在 Bloom 里「可能存在」，只能靠 rebuild 从 DB 重新同步。

### 5.3 业务接入 — 以店铺为例

[`ShopServiceImpl.queryById`](../hm-dianping/src/main/java/com/hmdp/service/impl/ShopServiceImpl.java)：

```java
if (!bloomFilterManager.mightContain(BloomFilterDomain.SHOP, id)) {
    return Result.fail("店铺不存在！");
}
Shop shop = queryShopFromCache(id);  // 穿透/击穿/雪崩策略
if (shop == null) {
    bloomFilterManager.recordFalsePositive(BloomFilterDomain.SHOP);
    return Result.fail("店铺不存在！");
}
```

**三层防护叠加**：

```text
第1层 Bloom   → 挡「一定不存在」的 id（零 DB）
第2层 Redis   → 挡「存在但已缓存」的 id（零 DB）
第3层 空值缓存 → 挡「Bloom 误判存在但 DB 无」的 id（仅首次打 DB）
```

`recordFalsePositive` 用于监控：Bloom 说「可能存在」但 DB 查无，说明可能是误判或 rebuild 滞后，指标 `hmdp.bloom.false_positive` 会上涨。

### 5.4 循环依赖处理

`BloomFilterManager` 需要 `IShopService.list()` 做 rebuild，而 `ShopServiceImpl` 又依赖 Manager。

解决：`@Lazy` 注入 Service，Spring 延迟解析，打破循环。

---

## 6. 运维与可观测性

### 6.1 运维 API（ADMIN）

| 接口 | 作用 |
|------|------|
| `GET /admin/bloom/status` | 各域是否 initialized、估计元素数 |
| `POST /admin/bloom/rebuild/{shop\|blog\|voucher}` | 单域重建 |
| `POST /admin/bloom/rebuild-all` | 全量重建 |

需 ADMIN 登录（`@RequireRole`），不走 public 白名单。

### 6.2 Prometheus 指标

| 指标 | 含义 | 面试怎么说 |
|------|------|-----------|
| `hmdp.bloom.reject{domain}` | Bloom 拦截次数 | 穿透攻击量 / 无效 id 量 |
| `hmdp.bloom.false_positive{domain}` | 误判次数 | rebuild 是否滞后、FPR 配置是否合理 |
| `hmdp.bloom.rebuild` | 重建耗时 | 数据量增长后 rebuild 是否变慢 |

### 6.3 健康检查

`BloomFilterHealthIndicator`（Actuator `bloomFilterHealth`）：各 enabled 域的 filter 是否 `isExists()`。

---

## 7. 完整请求时序（面试画出来加分）

以 `GET /shop/999999` 为例：

```mermaid
sequenceDiagram
    participant Client
    participant ShopService
    participant BloomManager
    participant RedisBloom as Redis_Bloom
    participant RedisCache as Redis_Cache
    participant MySQL

    Client->>ShopService: GET /shop/999999
    ShopService->>BloomManager: mightContain(SHOP, 999999)
    BloomManager->>RedisBloom: contains(999999)
    RedisBloom-->>BloomManager: false
    BloomManager-->>ShopService: false + reject++
    ShopService-->>Client: 店铺不存在（无 Cache/DB 访问）
```

以 `GET /shop/1`（正常店铺）为例：

```text
mightContain(1) → true
→ queryShopFromCache → Redis 命中 → 返回（零 DB）
```

以 Bloom 误判 + 已删除店铺为例：

```text
mightContain(deletedId) → true（误判）
→ Redis 未命中 → DB 查无 → 写空值缓存 → recordFalsePositive
→ 等下次 rebuild 后，deletedId 不再在 Bloom 里
```

---

## 8. 关键设计决策 & 为什么这么做

| 决策 | 为什么 | 好处 |
|------|--------|------|
| 抽象 `BloomFilterManager` | 三域逻辑相同，避免复制粘贴 | 新增域只需加 enum + 配置 + 业务一行调用 |
| fail-open 默认 true | Redis 是增强组件，不应成为单点故障 | 生产可用性优先 |
| 启动 rebuildAll 而非仅 add | 保证与 DB 完全一致，修复 Redis 被清空 | 消除旧代码 `isExists()` 跳过拦截的漏洞 |
| 新增时 add + 定时 rebuild | 标准 Bloom 不能删 | 写路径实时、删路径靠 rebuild 收敛 |
| 分批 add（1000） | 万级 id rebuild 不阻塞启动太久 | 启动时间可控 |
| 分布式锁 init/rebuild | 多实例部署时防重复 | 适合 K8s 水平扩展 |
| 指标分 domain tag | 各域流量特征不同 | 可定位哪条链路被攻击 |
| 不用 CacheClient 内嵌 Bloom | 职责分离 | Service 层语义清晰，Bloom 可独立测试 |

---

## 9. 面试常见问题 & 参考回答

### Q1：布隆过滤器的原理？

**答**：本质是一个位数组 + 多个 hash 函数。添加元素时，对 id 做 k 次 hash，把对应位设为 1；查询时，同样 k 次 hash，若有任一位为 0 则**一定不存在**，全部为 1 则**可能存在**。

- **无假阴性**：说「不存在」一定不存在
- **有假阳性**：说「存在」可能实际不存在（概率由 FPR 控制）

### Q2：误判率 0.01 是什么意思？

**答**：在配置的预期元素数下，不存在的 id 被误判为「可能存在」的概率约 1%。100 次无效请求中约 1 次会多查一次 DB，其余 99 次被 Bloom 直接挡掉。可通过降低 FPR 或增大 `expected-insertions` 调整，代价是更多 Redis 内存。

### Q3：Bloom 和空值缓存有什么区别？为什么要两个都用？

**答**：

- Bloom 挡的是「从未出现过的 id」，**零 DB**
- 空值缓存挡的是「Bloom 误判存在或已删除但尚未 rebuild 的 id」，**首次打 DB，后续 TTL 内零 DB**

两者互补，缺一个都有漏洞。

### Q4：删除数据后 Bloom 怎么办？

**答**：标准 Bloom 不支持删元素。我们的策略：

1. 删除后短窗口内 Bloom 仍「可能存在」→ DB 返回 null + 空值缓存兜底
2. 每日定时 rebuild 从 DB 全量同步，已删 id 自然消失
3. 若要求实时删除，可升级为 Counting Bloom 或版本化双 filter 切换

### Q5：Redis 挂了怎么办？

**答**：`fail-open: true` 时，`mightContain` 异常或未就绪会返回 true（放行），业务降级为「无 Bloom 防护」，靠限流 + 空值缓存 + DB 硬抗。同时告警 `bloomFilterHealth` DOWN。

### Q6：为什么笔记也要加 Bloom？店铺不是已经有了吗？

**答**：改造前 `GET /blog/{id}` **直接 `getById`，无缓存无 Bloom**，是更容易被扫的公开接口。笔记 id 空间大、接口公开，穿透风险不低于店铺。

### Q7：多实例部署 rebuild 会冲突吗？

**答**：`rebuild` 用 Redisson `tryLock`，同一 domain 只有一个实例执行；其他实例跳过并打 warn 日志。init 用 `lock()` 阻塞等待，保证只有一个实例 init。

### Q8：怎么验证 Bloom 生效？

**答**：

```bash
# 伪造 id 应秒拒
curl http://127.0.0.1:8081/shop/999999
curl http://127.0.0.1:8081/blog/999999

# 看指标
curl http://127.0.0.1:8081/actuator/prometheus | findstr bloom

# 看健康
curl http://127.0.0.1:8081/actuator/health
```

集成测试：`BloomFilterManagerTest`、`BlogBloomWebTest`、`VoucherBloomWebTest`。

### Q9：简历上怎么写一句话？

**答**：

> 设计并实现基于 Redisson 的多域布隆过滤器防穿透方案，统一管理店铺/笔记/优惠券三条读链路，支持启动预热、定时重建、Prometheus 监控与 fail-open 降级，将恶意随机 ID 的数据库访问降至 near-zero。

---

## 10. 代码文件索引

| 文件 | 职责 |
|------|------|
| [`bloom/BloomFilterDomain.java`](../hm-dianping/src/main/java/com/hmdp/bloom/BloomFilterDomain.java) | SHOP / BLOG / VOUCHER 枚举 |
| [`bloom/BloomFilterManager.java`](../hm-dianping/src/main/java/com/hmdp/bloom/BloomFilterManager.java) | 核心：mightContain / add / rebuild |
| [`config/BloomFilterProperties.java`](../hm-dianping/src/main/java/com/hmdp/config/BloomFilterProperties.java) | YAML 配置绑定 |
| [`bloom/BloomFilterHealthIndicator.java`](../hm-dianping/src/main/java/com/hmdp/bloom/BloomFilterHealthIndicator.java) | Actuator 健康检查 |
| [`config/BloomFilterRebuildScheduler.java`](../hm-dianping/src/main/java/com/hmdp/config/BloomFilterRebuildScheduler.java) | 定时重建 |
| [`controller/BloomFilterAdminController.java`](../hm-dianping/src/main/java/com/hmdp/controller/BloomFilterAdminController.java) | ADMIN 运维 API |
| [`config/CacheWarmupRunner.java`](../hm-dianping/src/main/java/com/hmdp/config/CacheWarmupRunner.java) | 启动时 rebuildAll |
| [`service/impl/ShopServiceImpl.java`](../hm-dianping/src/main/java/com/hmdp/service/impl/ShopServiceImpl.java) | 店铺接入 |
| [`service/impl/BlogServiceImpl.java`](../hm-dianping/src/main/java/com/hmdp/service/impl/BlogServiceImpl.java) | 笔记接入 |
| [`service/impl/VoucherServiceImpl.java`](../hm-dianping/src/main/java/com/hmdp/service/impl/VoucherServiceImpl.java) | 优惠券接入 |
| [`service/impl/VoucherOrderServiceImpl.java`](../hm-dianping/src/main/java/com/hmdp/service/impl/VoucherOrderServiceImpl.java) | 秒杀接入 |

---

## 11. 推荐学习顺序

1. **理解穿透** — 读 `CacheClient.queryWithPassThrough` 空值缓存逻辑
2. **读 mightContain** — 理解 fail-open、懒 init、reject 计数
3. **读 rebuild** — 理解为什么不能 delete、为什么要定时重建
4. **跟一条请求** — `GET /shop/999999` vs `GET /shop/1`
5. **看指标** — Prometheus + false_positive 含义
6. **跑测试** — `BloomFilterManagerTest`（需 Redis）

---

## 12. 与原版黑马点评的差异（面试对比）

| 维度 | 原版/改造前 | 本项目改造后 |
|------|-------------|--------------|
| 覆盖范围 | 仅店铺，且逻辑分散 | 店铺 + 笔记 + 优惠券 |
| 冷启动 | `isExists()` 为 false 时不拦截 | 懒 init + 启动 rebuildAll |
| 配置 | 硬编码 10000/0.01 | YAML 可配，分域 |
| 删除一致性 | 无策略 | 定时 rebuild |
| 可观测 | 无 | Prometheus + Health + Admin API |
| 降级 | 无 | fail-open |

---

## 13. 延伸思考（进阶面试）

1. **双 Bloom 无锁切换**：rebuild 时写 `shop:bloom:v2`，完成后原子改别名，缩短 rebuild 窗口内 filter 为空的风险
2. **Sharding Bloom**：单域 id 过亿时按 id 范围分片多个 filter
3. **Redis Cluster**：Redisson Bloom 在 cluster 模式的注意事项
4. **与网关限流配合**：Bloom 挡无效 id，网关挡 QPS，WAF 挡 IP
5. **P3 扩展**：订单 id Bloom、CacheClient 回调式统一拦截

---

*文档版本：与 Bloom Filter 企业级改造（P0→P1→P2）同步。*
