# 分库、Feign 与 Search BFF

> **阅读时间**：约 35 分钟  
> **前置**：[MICROSERVICES.md](./MICROSERVICES.md) 第 5–6 节

---

## 1. 为什么分库

微服务拆分后，每个限界上下文拥有 **独立 Schema**，避免：

- 单库成为瓶颈与发布耦合
- 跨团队改同一库表冲突
- 无法按域独立扩容

本项目采用 **4 个业务库** + gateway/search **无库**。

---

## 2. 库表归属

建库脚本：`sql/micro/00_create_databases.sql`

| 数据库 | 服务 | 表 |
|--------|------|-----|
| `hmdp_user` | user-service:8081 | tb_user, tb_user_info, tb_sign |
| `hmdp_shop` | shop-service:8082 | tb_shop, tb_shop_type |
| `hmdp_voucher` | voucher-service:8083 | tb_voucher, tb_seckill_voucher, tb_voucher_order |
| `hmdp_social` | social-service:8084 | tb_blog, tb_blog_comments, tb_follow, tb_notify |

**Legacy 单库 `hmdp`**：Docker 初始化时仍创建（`docker-compose.micro.yml` 挂载 `hm-dianping/.../hmdp.sql`），用于 `sql/micro/seed_from_monolith.sql` **一次性复制**到分库。运行时微服务应连分库，不应写 `hmdp`（除非 deprecated 单体）。

### JDBC 配置

各服务 `application.yml` / `application-dev.yaml` 示例：

```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3307/hmdp_voucher?...
```

`search-service` 在 `application.yml` 中 **排除** DataSource 与 MyBatis 自动配置，无 JDBC。

---

## 3. 跨库引用策略

**没有跨库外键。** 例如：

- `tb_voucher.shop_id` 指向 shop 域，不在 DB 层 enforce
- `tb_blog.user_id` 指向 user 域
- `tb_voucher_order.user_id` / `voucher_id` 均在 voucher 库

### 面试题：「订单里的 shopId 怎么保证有效？」

**参考答法**：

1. 创建券时 MERCHANT 角色 + 业务校验店铺归属（shop 域或缓存）
2. 下单时 voucher 记录已绑定 shopId，秒杀只关心 voucherId
3. 展示层需要店铺名时 Feign 或前端二次查询
4. 极端情况依赖 **业务补偿与对账**，非 2PC

---

## 4. 数据迁移 Runbook（开发）

```bash
# Docker 首次启动已导入 hmdp 单库
docker compose -f docker-compose.micro.yml up -d

# 执行分库 seed（容器内或 mysql 客户端）
# 脚本：sql/micro/seed_from_monolith.sql
```

生产迁移需：停写 → 导出分域表 → 校验行数 → 切流量 → 回滚预案（文档级建议，本项目为教学仓库）。

---

## 5. Feign 契约层 `hmdp-api`

### 5.1 设计原则

- **接口与 DTO 集中**在 api 模块，避免服务间循环依赖
- 使用 `@FeignClient(name = "Nacos服务名")` + `fallbackFactory` 降级
- Internal 路径前缀 `/internal/**`，不对外暴露给浏览器

### 5.2 客户端一览

| Client | 服务名 | 方法 | 调用方 |
|--------|--------|------|--------|
| `UserFeignClient` | hmdp-user-service | `GET /internal/user/{id}` | social-service |
| `ShopFeignClient` | hmdp-shop-service | `GET /internal/shop/search` | search-service |
| `BlogFeignClient` | hmdp-social-service | `GET /internal/blog/search` | search-service |

实现类：

- `UserRemoteHelper` — social-service
- `SearchServiceImpl` — search-service

Fallback：`hmdp-api/.../fallback/*FeignFallbackFactory.java` — 返回空列表或默认昵称，防雪崩。

### 5.3 启用 Feign

各服务启动类 `@EnableFeignClients(basePackages = "com.hmdp.api.client")`（或等价配置）。

---

## 6. Search BFF（8085）

### 6.1 为何独立 search-service

- **查询**是跨域读操作，与写模型分离
- 聚合 shop + blog 结果，避免 Gateway 承担业务编排
- 无 DB：当前 **Feign + 内存合并**，后续可换 ES 而不动 shop/social

### 6.2 请求路径

```
GET /search?q=keyword
  → Gateway → search-service
  → ShopFeignClient.search(keyword)
  → BlogFeignClient.search(keyword)
  → 合并为统一 Result（店铺 + 笔记列表）
```

代码：`hmdp-search-service/.../SearchServiceImpl.java`

### 6.3 与 Gateway 的区别（面试常问）

| | Gateway | search BFF |
|--|---------|------------|
| 职责 | 路由、鉴权、限流 | 业务聚合 |
| 技术 | SCG Reactive | Servlet + Feign |
| 状态 | 无业务 DB | 无 DB（可扩展 ES） |

---

## 7. Internal Controller

| 控制器 | 服务 | 端点 |
|--------|------|------|
| `InternalUserController` | user | `/internal/user/{id}` |
| `InternalShopController` | shop | `/internal/shop/search` |
| `InternalBlogController` | social | `/internal/blog/search` |

安全：见 [MICROSERVICES_AUTH.md](./MICROSERVICES_AUTH.md) 第 7 节 — 当前内网信任，生产应加固。

---

## 8. 环境变量矩阵（常用）

| 变量 | 默认 | 说明 |
|------|------|------|
| `NACOS_ADDR` | 127.0.0.1:8848 | 注册中心 |
| `SENTINEL_DASHBOARD` | 127.0.0.1:8858 | 限流控制台 |
| `ROCKETMQ_NAMESRV` | 127.0.0.1:9876 | MQ |
| `HMDP_DB_HOST` | 127.0.0.1 | MySQL 主机 |
| `HMDP_REDIS_HOST` | 127.0.0.1 | Redis |
| `HMDP_REDIS_PORT` | 16379 | 主 Redis |

端口 MySQL 固定映射 **3307**（compose 文件）。

---

## 9. 口述模板

「我们按 DDD 拆了四个 MySQL 库，服务各管各表，跨库只用 ID 关联。服务间读聚合用 OpenFeign，契约在 hmdp-api，带 Fallback。搜索单独做 BFF，没有数据库，Feign 调 shop 和 social 的 internal 搜索再合并，以后可以无缝换成 Elasticsearch。」

---

## 10. 相关文档

- 鉴权与 internal 安全：[MICROSERVICES_AUTH.md](./MICROSERVICES_AUTH.md)
- 秒杀写库：[MICROSERVICES_SECKILL.md](./MICROSERVICES_SECKILL.md)
- 对照单体单库：[MICROSERVICES_VS_MONOLITH.md](./MICROSERVICES_VS_MONOLITH.md)
