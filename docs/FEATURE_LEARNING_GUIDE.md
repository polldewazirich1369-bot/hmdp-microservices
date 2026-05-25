# hmdp 魔改版 — 功能与代码学习指南

> **注意**：本文档主要面向 **legacy 单体** `hm-dianping`（8081 直连）。  
> **微服务为默认部署**，请优先阅读 [MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md) 与 [MICROSERVICES_MODULE_CHECKLIST.md](./MICROSERVICES_MODULE_CHECKLIST.md)。

本文档面向**学习/复习**用途，系统介绍项目在黑马点评原版基础上的全部改进：做了什么、为什么做、代码在哪、数据怎么流转。建议配合 [ARCHITECTURE.md](../ARCHITECTURE.md)、[MANUAL_TEST.md](./MANUAL_TEST.md) 和 Knife4j（单体 `http://127.0.0.1:8081/doc.html`；微服务 8081–8085 各 `/doc.html`）一起阅读。

---

## 1. 项目结构速览

```text
hmdp/
├── hm-dianping/              # Spring Boot 后端（8081）
│   └── src/main/java/com/hmdp/
│       ├── controller/       # REST 接口
│       ├── service/impl/     # 业务逻辑
│       ├── config/           # 预热、定时任务、监控、TraceId、Bloom 配置
│       ├── bloom/            # 布隆过滤器统一管理
│       ├── utils/            # JWT、缓存、限流、Redis 常量
│       └── entity/ dto/      # 实体与传输对象
├── nginx-1.18.0/html/hmdp/   # Vue + Element 静态前端（8080）
├── sql/                      # 数据库迁移脚本（按序号执行）
└── docs/                     # 测试与学习文档
```

**技术栈**：Spring Boot 2.3、MyBatis-Plus、Redis/Redisson、Redis Stream、JWT、Nginx。

---

## 2. 功能地图（按业务域）

| 域 | 核心能力 | 学习重点 |
|----|----------|----------|
| 认证 | JWT + Redis 双 Token、密码登录、RBAC | 无状态 JWT + 有状态会话混合 |
| 店铺 | 缓存四件套、Bloom 防穿透、GEO、搜索 | 穿透/击穿/雪崩、布隆过滤器 |
| 秒杀 | Lua 预扣、Stream 异步落库、DLQ、轮询 | 高并发削峰、最终一致性 |
| 社交 | Feed、点赞、关注、二级评论、消息通知 | Redis ZSet/Set、推模式 Feed |
| 优惠券 | 领取、秒杀、支付、核销 | 订单状态机 |
| 用户 | 资料编辑、签到 BitMap、积分激励 | Redis BitMap、业务奖励 |
| 商户 | 店铺归属、面板统计、发券、核销 | 轻量 RBAC |
| 工程 | SmsSender、TraceId、Docker、CI | 可插拔、可观测 |

---

## 3. 认证与安全

### 3.1 双 Token 机制

| Token | 存储 | 有效期 | 用途 |
|-------|------|--------|------|
| Access Token | JWT（含 userId、jti） | 15 分钟 | 每次请求 Header `authorization` |
| Refresh Token | 仅 Redis `login:refresh:{token}` | 7 天 | `POST /user/refresh` 换新对 |

**关键代码**：

- 签发/轮换：[`AuthTokenService.java`](../hm-dianping/src/main/java/com/hmdp/service/AuthTokenService.java)
- 拦截续期：[`RefreshTokenInterceptor.java`](../hm-dianping/src/main/java/com/hmdp/utils/RefreshTokenInterceptor.java)
- 登录入口：[`UserController.java`](../hm-dianping/src/main/java/com/hmdp/controller/UserController.java)
- 前端自动刷新：[`common.js`](../nginx-1.18.0/html/hmdp/js/common.js)（axios 拦截器）

**学习要点**：Access Token 过期后不必重新登录；Refresh Token 轮换可防止长期盗用；登出时同时删 JWT 会话与 Refresh。

### 3.2 RBAC 角色

| 角色 | 典型能力 |
|------|----------|
| USER | 发笔记、评论、领券、秒杀 |
| MERCHANT | 发券、管理自己的店铺、核销订单 |
| ADMIN | 全部写操作 |

实现：[`@RequireRole`](../hm-dianping/src/main/java/com/hmdp/annotation/RequireRole.java) + [`RoleInterceptor.java`](../hm-dianping/src/main/java/com/hmdp/utils/RoleInterceptor.java)

### 3.3 密码登录

- 接口：`POST /user/login`，body 支持 `{phone, code}` 或 `{phone, password}`
- 测试账号见 [README.md](../README.md)；密码脚本：[`sql/05_user_passwords.sql`](../sql/05_user_passwords.sql)
- 页面：[`login2.html`](../nginx-1.18.0/html/hmdp/login2.html)

---

## 4. 店铺与缓存

### 4.1 缓存四件套

| 问题 | 方案 | 代码 |
|------|------|------|
| 穿透 | 空值缓存 + **Bloom Filter** | [`BloomFilterManager`](../hm-dianping/src/main/java/com/hmdp/bloom/BloomFilterManager.java) + 各 Service 读路径 |
| 击穿 | 逻辑过期 + 异步重建 | [`CacheClient.queryWithLogicalExpire`](../hm-dianping/src/main/java/com/hmdp/utils/CacheClient.java) |
| 雪崩 | TTL 随机抖动 | [`CacheClient.randomTtl`](../hm-dianping/src/main/java/com/hmdp/utils/CacheClient.java) |
| 预热 | 启动加载类型/热店/GEO/库存/Bloom | [`CacheWarmupRunner`](../hm-dianping/src/main/java/com/hmdp/config/CacheWarmupRunner.java) |

### 4.1.1 布隆过滤器（企业级）

**统一管理** [`BloomFilterManager`](../hm-dianping/src/main/java/com/hmdp/bloom/BloomFilterManager.java)，配置见 `application.yaml` → `hmdp.bloom`。

| 域 | Redis Key | 读拦截点 | 写入时机 |
|----|-----------|----------|----------|
| 店铺 | `shop:bloom` | `ShopServiceImpl.queryById` | `saveShop`、`rebuildAll` |
| 笔记 | `blog:bloom` | `queryBlogById`、`collectBlog` | `saveBlog`、`rebuildAll` |
| 优惠券 | `voucher:bloom` | `claimVoucher`、`seckillVoucher` | `VoucherServiceImpl.save`、`rebuildAll` |

```java
// 典型用法 — 一定不存在则直接拒绝，可能存在则继续查缓存/DB
if (!bloomFilterManager.mightContain(BloomFilterDomain.SHOP, id)) {
    return Result.fail("店铺不存在！");
}
```

**运维能力**：

- 定时重建：[`BloomFilterRebuildScheduler`](../hm-dianping/src/main/java/com/hmdp/config/BloomFilterRebuildScheduler.java)（默认每天 3:00）
- 手动重建：`POST /admin/bloom/rebuild/{domain}`、`POST /admin/bloom/rebuild-all`（ADMIN）
- 状态查询：`GET /admin/bloom/status`
- 监控：`hmdp.bloom.reject`、`hmdp.bloom.false_positive`、`hmdp.bloom.rebuild`
- 健康检查：Actuator `bloomFilterHealth`

**深入学习**：详见 [BLOOM_FILTER_GUIDE.md](./BLOOM_FILTER_GUIDE.md)（原理、设计决策、面试问答）

**删除说明**：标准 Bloom 不能删单个 id；删除实体后 id 仍「可能存在」，由 DB 返回 null + 空值缓存兜底；定时 rebuild 从 DB 全量同步以收敛误判。

### 4.2 店铺类型缓存

- 预热写入：`cache:shop:type:list`
- 读取：[`ShopTypeServiceImpl.queryTypeListCached`](../hm-dianping/src/main/java/com/hmdp/service/impl/ShopTypeServiceImpl.java)

### 4.3 GEO 附近店铺

- 接口：`GET /shop/of/type?typeId=&x=&y=`
- 页面：[`map.html`](../nginx-1.18.0/html/hmdp/map.html)
- Redis：`shop:geo:{typeId}`

### 4.4 搜索

| 方式 | 接口/页面 | 说明 |
|------|-----------|------|
| 仅店铺 | `GET /shop/of/name` + `shop-list.html?name=` | 首页早期搜索 |
| 店铺+笔记 | `GET /search?q=` + [`search-result.html`](../nginx-1.18.0/html/hmdp/search-result.html) | 联合搜索，无 ES |

实现：[`SearchController`](../hm-dianping/src/main/java/com/hmdp/controller/SearchController.java) → [`SearchServiceImpl`](../hm-dianping/src/main/java/com/hmdp/service/impl/SearchServiceImpl.java)

---

## 5. 秒杀全链路

```mermaid
sequenceDiagram
    participant User
    participant API
    participant Redis
    participant Stream
    participant MySQL
    User->>API: POST /voucher-order/seckill/{id}
    API->>Redis: Lua 扣库存+去重
    API-->>User: 返回 orderId
    API->>Stream: XADD stream.orders
    Stream->>MySQL: 消费者落库 tb_voucher_order
    User->>API: GET /voucher-order/{id} 轮询
```

| 步骤 | 说明 | 代码 |
|------|------|------|
| 限流 | 全局 500/s + 用户 1/s | [`RateLimitHelper`](../hm-dianping/src/main/java/com/hmdp/utils/RateLimitHelper.java) |
| 预扣 | Lua 脚本原子扣库存 | [`seckill.lua`](../hm-dianping/src/main/resources/seckill.lua) |
| 异步 | Redis Stream 消费者 | [`VoucherOrderServiceImpl`](../hm-dianping/src/main/java/com/hmdp/service/impl/VoucherOrderServiceImpl.java) |
| 重试 | Pending 超 3 次进 DLQ | `stream.orders:dlq` |
| 前端 | 1s 轮询最多 10 次 | [`shop-detail.html`](../nginx-1.18.0/html/hmdp/shop-detail.html) |

**订单状态**（`tb_voucher_order.status`）：

| 值 | 含义 |
|----|------|
| 1 | 待支付 |
| 2 | 已支付 |
| 3 | 已核销 |
| 4 | 已取消 |

**15 分钟未支付自动取消**：[`OrderExpireScheduler`](../hm-dianping/src/main/java/com/hmdp/config/OrderExpireScheduler.java)（定时扫描 status=1 且超时，释放秒杀库存）

---

## 6. 优惠券生命周期

```mermaid
stateDiagram-v2
    [*] --> 领取或秒杀: POST claim / seckill
    领取或秒杀 --> 待支付: status=1 秒杀异步落库
    领取或秒杀 --> 已支付: 普通券直接 status=2
    待支付 --> 已支付: POST /pay/{id}
    待支付 --> 已取消: 15min 超时
    已支付 --> 已核销: POST /use 或 /verify
```

| 动作 | 接口 | 谁可以 | 代码 |
|------|------|--------|------|
| 领取普通券 | `POST /voucher/{id}/claim` | 登录 USER | [`VoucherServiceImpl.claimVoucher`](../hm-dianping/src/main/java/com/hmdp/service/impl/VoucherServiceImpl.java) |
| 秒杀 | `POST /voucher-order/seckill/{id}` | 登录 USER | 见上一节 |
| 模拟支付 | `POST /voucher-order/pay/{id}` | 订单本人 | [`VoucherOrderServiceImpl.payOrder`](../hm-dianping/src/main/java/com/hmdp/service/impl/VoucherOrderServiceImpl.java) |
| 用户使用 | `POST /voucher-order/use/{id}` | 订单本人，status=2 | 同上 `useOrder` |
| 商户核销 | `POST /voucher-order/verify` body `{orderId}` | MERCHANT/ADMIN | 同上 `verifyOrder` |
| 我的券包 | `GET /voucher-order/my` | 登录用户 | [`my-vouchers.html`](../nginx-1.18.0/html/hmdp/my-vouchers.html) |

---

## 7. 笔记与社交

### 7.1 笔记 CRUD

| 操作 | 接口 | 前端 |
|------|------|------|
| 发布 | `POST /blog` | [`blog-edit.html`](../nginx-1.18.0/html/hmdp/blog-edit.html) |
| 编辑 | `PUT /blog/{id}` | `blog-edit.html?id=` |
| 删除 | `DELETE /blog/{id}` | [`info.html`](../nginx-1.18.0/html/hmdp/info.html)、[`blog-detail.html`](../nginx-1.18.0/html/hmdp/blog-detail.html) |
| 热点 | `GET /blog/hot` | [`index.html`](../nginx-1.18.0/html/hmdp/index.html) |

删除时同步清理：Feed ZSet、点赞 ZSet（[`BlogServiceImpl.deleteBlog`](../hm-dianping/src/main/java/com/hmdp/service/impl/BlogServiceImpl.java)）

### 7.2 点赞

- 接口：`PUT /blog/like/{id}`
- Redis：`blog:liked:{blogId}`（ZSet，score 为时间戳）
- DB：`tb_blog.liked` 计数

### 7.3 收藏（新增）

- 接口：`PUT /blog/collect/{id}`（toggle）、`GET /blog/of/collect`
- Redis Set：`blog:collect:{userId}`
- 前端：blog-detail 星标、info「收藏」Tab

代码：[`BlogServiceImpl.collectBlog`](../hm-dianping/src/main/java/com/hmdp/service/impl/BlogServiceImpl.java)

### 7.4 关注与 Feed

| 能力 | 接口 | Redis |
|------|------|-------|
| 关注/取关 | `PUT /follow/{id}/{true\|false}` | `follows:{userId}` Set |
| 是否关注 | `GET /follow/or/not/{id}` | DB + Redis |
| 共同关注 | `GET /follow/common/{id}` | Set 交集 |
| 粉丝列表 | `GET /follow/followers/{id}` | DB `tb_follow` |
| 关注 Feed | `GET /blog/of/follow` | `feed:{userId}` ZSet |

发笔记时推送到粉丝 Feed：[`BlogServiceImpl.saveBlog`](../hm-dianping/src/main/java/com/hmdp/service/impl/BlogServiceImpl.java)

### 7.5 二级评论

- 接口：`POST /blog-comments`、`GET /blog-comments/of/{blogId}`
- `parentId=0` 一级；`parentId>0` 回复
- 页面：[`blog-detail.html`](../nginx-1.18.0/html/hmdp/blog-detail.html)

### 7.6 消息通知

**表**：`tb_notify`（脚本 [`sql/06_notify.sql`](../sql/06_notify.sql)）

| type | 触发点 |
|------|--------|
| LIKE | 点赞笔记 |
| COMMENT | 评论笔记 |
| FOLLOW | 被关注 |
| SECKILL | 秒杀订单落库 |

| 接口 | 说明 |
|------|------|
| `GET /notify/list` | 分页列表 |
| `GET /notify/unread` | 未读数 |
| `PUT /notify/read/{id}` | 单条已读 |
| `PUT /notify/read-all` | 全部已读 |

Redis 未读计数：`notify:unread:{userId}`  
页面：[`message.html`](../nginx-1.18.0/html/hmdp/message.html)；Tabbar 角标：[`footer.js`](../nginx-1.18.0/html/hmdp/js/footer.js)（30s 轮询）

代码：[`NotifyServiceImpl`](../hm-dianping/src/main/java/com/hmdp/service/impl/NotifyServiceImpl.java)

---

## 8. 用户中心

### 8.1 资料编辑

- 接口：`PUT /user/info`（nickName、city、introduce、gender、birthday、**icon**）
- 页面：[`info-edit.html`](../nginx-1.18.0/html/hmdp/info-edit.html)
- 头像：先 `POST /upload/blog` 上传，再把路径写入 `icon`

代码：[`UserInfoServiceImpl.updateMyInfo`](../hm-dianping/src/main/java/com/hmdp/service/impl/UserInfoServiceImpl.java)

### 8.2 签到与积分激励

**BitMap 签到**：

- Redis Key：`sign:{userId}:{yyyyMM}`，第 `dayOfMonth-1` 位为 1 表示已签
- 接口：`POST /user/sign`、`GET /user/sign/count`
- 返回：[`SignStatusVO`](../hm-dianping/src/main/java/com/hmdp/dto/SignStatusVO.java)（连续天数、今日是否已签、积分）

**连续 7 天奖励**：

- 条件：`continuousCount >= 7`
- 防重：Redis `sign:reward:{userId}:{yyyyMM}`（SETNX）
- 奖励：`tb_user_info.credits += 10`
- 代码：[`UserServiceImpl.tryGrantSignReward`](../hm-dianping/src/main/java/com/hmdp/service/impl/UserServiceImpl.java)

```java
// 从 today 往前数连续 1 的位数
for (int i = dayOfMonth - 1; i >= 0; i--) {
    if (getBit(key, i)) count++; else break;
}
```

---

## 9. 商户能力

### 9.1 店铺归属

- 迁移：[`sql/07_shop_owner.sql`](../sql/07_shop_owner.sql) — `tb_shop.owner_id`
- 测试：userId=2（MERCHANT 13838411438）绑定 shop 1~3

### 9.2 商户面板

| 接口 | 返回 |
|------|------|
| `GET /shop/merchant/my` | 我管理的店铺列表 |
| `GET /shop/merchant/dashboard` | 店铺 + 券数 + 已核销数 + UV |

DTO：[`MerchantShopVO`](../hm-dianping/src/main/java/com/hmdp/dto/MerchantShopVO.java)  
页面：[`merchant-dashboard.html`](../nginx-1.18.0/html/hmdp/merchant-dashboard.html)（含订单号核销输入框）

逻辑：[`ShopServiceImpl.queryMerchantDashboard`](../hm-dianping/src/main/java/com/hmdp/service/impl/ShopServiceImpl.java)

---

## 10. 前端页面索引

| 页面 | 路径 | 主要功能 |
|------|------|----------|
| 首页 | `index.html` | 分类、热点笔记、联合搜索入口 |
| 登录 | `login.html` / `login2.html` | 验证码 / 密码登录 |
| 个人主页 | `info.html` | 笔记/粉丝/收藏/关注 Feed、签到 |
| 资料编辑 | `info-edit.html` | 昵称、头像、简介 |
| 发/编笔记 | `blog-edit.html` | 新建或 `?id=` 编辑 |
| 笔记详情 | `blog-detail.html` | 点赞、评论、收藏、编辑删除 |
| 店铺详情 | `shop-detail.html` | 券列表、秒杀轮询、领券 |
| 我的券包 | `my-vouchers.html` | 支付、核销 |
| 商户中心 | `merchant-dashboard.html` | 统计、发券、核销 |
| 消息 | `message.html` | 通知列表 |
| 搜索结果 | `search-result.html` | 店铺/笔记 Tab |
| 附近 | `map.html` | GEO 定位 |

公共：`js/common.js`（Token）、`js/footer.js`（Tabbar + 未读角标）、`css/theme.css`（主题）

---

## 11. 数据库迁移脚本（按序执行）

| 脚本 | 作用 |
|------|------|
| `sql/02_add_user_role.sql` | 用户角色 USER/MERCHANT/ADMIN |
| `sql/04_voucher_order_unique.sql` | 秒杀一人一单唯一索引 |
| `sql/05_user_passwords.sql` | 测试账号密码 123456 |
| `sql/06_notify.sql` | 消息通知表 tb_notify |
| `sql/07_shop_owner.sql` | 店铺 owner_id 归属 |

基础库表：[`hm-dianping/src/main/resources/db/hmdp.sql`](../hm-dianping/src/main/resources/db/hmdp.sql)

---

## 12. Redis Key 速查

| Key 模式 | 类型 | 用途 |
|----------|------|------|
| `login:token:{jti}` | Hash | Access 会话 |
| `login:refresh:{token}` | Hash | Refresh Token |
| `cache:shop:{id}` | String | 店铺缓存 |
| `cache:shop:hot:{id}` | String | 热门店逻辑过期 |
| `cache:shop:type:list` | String | 店铺类型列表 |
| `shop:bloom` | BloomFilter | 店铺 id 存在性 |
| `blog:bloom` | BloomFilter | 笔记 id 存在性 |
| `voucher:bloom` | BloomFilter | 优惠券 id 存在性 |
| `shop:geo:{typeId}` | GEO | 附近店铺 |
| `shop:uv:{id}` | HyperLogLog | 店铺 UV |
| `blog:uv:{id}` | HyperLogLog | 笔记 UV |
| `blog:liked:{id}` | ZSet | 点赞用户 |
| `blog:collect:{userId}` | Set | 收藏笔记 id |
| `feed:{userId}` | ZSet | 关注 Feed |
| `follows:{userId}` | Set | 关注的人 |
| `sign:{userId}:{yyyyMM}` | BitMap | 签到 |
| `sign:reward:{userId}:{yyyyMM}` | String | 本月是否已领 7 日奖励 |
| `seckill:stock:{voucherId}` | String | 秒杀库存 |
| `stream.orders` | Stream | 异步订单 |
| `notify:unread:{userId}` | String | 未读消息数 |

常量定义：[`RedisConstants.java`](../hm-dianping/src/main/java/com/hmdp/utils/RedisConstants.java)

---

## 13. 工程化能力

| 能力 | 说明 | 位置 |
|------|------|------|
| 短信抽象 | dev Mock / prod 阿里云占位 | [`SmsSender`](../hm-dianping/src/main/java/com/hmdp/service/SmsSender.java)、`MockSmsSender`、`AliyunSmsSender` |
| TraceId | 请求链路 MDC + 响应头 | [`TraceIdFilter`](../hm-dianping/src/main/java/com/hmdp/config/TraceIdFilter.java) |
| 监控 | Actuator + Prometheus | `/actuator/prometheus` |
| Docker | 中间件 + 后端镜像 | [`docker-compose.yml`](../docker-compose.yml)、[`hm-dianping/Dockerfile`](../hm-dianping/Dockerfile) |
| CI | GitHub Actions 跑测试 | [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) |

---

## 14. 推荐学习路径

### 路径 A：按难度（适合第一次通读）

1. **登录与 Token** → `UserController` + `common.js`
2. **店铺缓存 + Bloom** → `ShopServiceImpl` + `CacheClient`
3. **笔记点赞/Feed** → `BlogServiceImpl`
4. **秒杀** → `seckill.lua` + `VoucherOrderServiceImpl`
5. **消息通知** → `NotifyServiceImpl` + 各 Service 触发点
6. **券生命周期** → `VoucherServiceImpl` + `VoucherOrderServiceImpl`
7. **签到 BitMap** → `UserServiceImpl.buildSignStatus`

### 路径 B：按一次完整用户故事

1. 密码登录 → 首页搜「茶」→ `search-result.html`
2. 进店铺 → 领普通券 / 秒杀 → `my-vouchers.html` 支付 → 核销
3. 发笔记 → 他人点赞评论 → 作者收 `message.html` 通知
4. 个人页签到 7 天 → 得积分
5. MERCHANT 登录 → `merchant-dashboard.html` 看统计并核销

### 路径 C：面试/简历可讲亮点

- JWT + Redis 双 Token，支持服务端登出与 Refresh 轮换
- 秒杀：Lua + Stream + DLQ + 前端轮询 + 超时释放库存
- 缓存：穿透/击穿/雪崩 + Bloom + 逻辑过期
- 社交：Feed 推模式 + 消息通知 + 二级评论
- 业务闭环：领券/秒杀/支付/核销状态机

---

## 15. 本地调试提示

```powershell
# 1. 启动 MySQL + Redis（或 docker compose up -d）
# 2. 执行 sql/02~07 迁移
# 3. 后端
cd hm-dianping
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
# 4. 前端
cd nginx-1.18.0
.\nginx.exe
```

- API 文档：http://127.0.0.1:8081/doc.html
- 手动验收清单：[MANUAL_TEST.md](./MANUAL_TEST.md)
- 压测说明：[LOAD_TEST.md](./LOAD_TEST.md)

**测试账号**：

| 手机号 | 角色 | 密码 |
|--------|------|------|
| 13686869696 | ADMIN | 123456 |
| 13838411438 | MERCHANT | 123456 |
| 13456789011 | USER | 123456 |

---

## 16. 与原版黑马点评的主要差异

| 原版常见能力 | 本项目的增强 |
|--------------|--------------|
| Session 登录 | JWT + Redis 双 Token |
| 短信登录 | + 密码登录 |
| 秒杀异步 | Redis Stream + DLQ + 订单轮询 |
| 店铺缓存 | + Bloom + 逻辑过期 + 预热 |
| 评论 | + 二级嵌套回复 |
| 无 | 消息中心、普通券领取、模拟支付/核销 |
| 无 | 签到积分、收藏、联合搜索、商户面板 |
| 无 | RBAC、UV 统计、CI/Docker |

---

如有新功能加入，建议在本文件末尾追加「版本记录」小节，并同步更新 [ARCHITECTURE.md](../ARCHITECTURE.md) 改进清单。
