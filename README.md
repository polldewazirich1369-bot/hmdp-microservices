# hmdp — 黑马点评（魔改版）

本地生活探店平台，基于原版教学项目补全并演进，适合作为简历项目。

## 技术栈

| 类别 | 技术 |
|------|------|
| 后端 | Spring Boot 2.3、MyBatis-Plus、JWT |
| 缓存/中间件 | Redis、Redisson、Redis Stream |
| 数据库 | MySQL 8.0 |
| 文档/监控 | Knife4j、Actuator、Prometheus |
| 前端 | Vue + Element + Nginx |

> 异步下单使用 **Redis Stream**（非 RabbitMQ）。

## 快速启动

### 1. 中间件（二选一）

**Docker（推荐）**

```bash
cd hmdp
docker compose up -d
```

**本地工具链**（见 [环境信息.md](../环境信息.md)）

- MySQL `127.0.0.1:3307`，库名 `hmdp`，账号 `root/root`
- Redis `127.0.0.1:16379`，密码 `123456`

首次部署需执行迁移脚本：

- `sql/02_add_user_role.sql` — 用户角色
- `sql/04_voucher_order_unique.sql` — 秒杀订单幂等唯一索引（可选）
- `sql/05_user_passwords.sql` — 测试账号密码
- `sql/06_notify.sql` — 消息通知表
- `sql/07_shop_owner.sql` — 店铺商户归属

### 2. 后端

```bash
cd hm-dianping
# 需要 JDK 17 编译（Lombok 兼容）
mvn spring-boot:run
```

访问：
- API：`http://localhost:8081`
- 接口文档：`http://localhost:8081/doc.html`
- 健康检查：`http://localhost:8081/actuator/health`

### 3. 前端

```bash
cd nginx-1.18.0
nginx.exe
```

访问：`http://localhost:8080`

## 测试账号

| 手机号 | 角色 | 权限 |
|--------|------|------|
| 13686869696 | ADMIN | 全部写操作 |
| 13838411438 | MERCHANT | 店铺/优惠券/上传 |
| 13456789011 | USER | 普通用户 |

验证码：调用 `/user/code` 后从 Redis `login:code:{phone}` 读取（开发环境）。

## 核心亮点

- JWT + Redis 双 Token（Access 15min + Refresh 7d 自动续期）
- 秒杀 Lua 预扣 + Stream 异步落库 + DLQ + 订单轮询
- 缓存穿透/击穿/雪崩组合策略 + Bloom Filter + HyperLogLog UV
- RBAC 轻量角色鉴权（USER / MERCHANT / ADMIN）
- Blog 评论、GEO 附近店铺、关注 Feed、**消息通知**、**普通券领取**、**模拟支付**等完整业务

## 运行测试

```bash
cd hm-dianping
mvn test
# 含 JaCoCo 覆盖率报告
mvn test jacoco:report
# 报告路径: target/site/jacoco/index.html
```

当前：**32+ 个自动化用例**（单元 / MockMvc / 集成 E2E）；JaCoCo 行覆盖率目标 **65%+**（需本地 MySQL+Redis 运行 `mvn test jacoco:report`）。

## 压测

见 [docs/LOAD_TEST.md](./docs/LOAD_TEST.md) — PowerShell 脚本或 JMeter `scripts/seckill-load-test.jmx`。

## 文档

- [docs/BLOOM_FILTER_GUIDE.md](./docs/BLOOM_FILTER_GUIDE.md) — **布隆过滤器改造：原理、代码、面试问答（推荐阅读）**
- [docs/FEATURE_LEARNING_GUIDE.md](./docs/FEATURE_LEARNING_GUIDE.md) — **功能与代码学习指南**
- [docs/MANUAL_TEST.md](./docs/MANUAL_TEST.md) — **手动测试清单与详细步骤**
- [ARCHITECTURE.md](./ARCHITECTURE.md) — 架构与改进清单
- [JWT-Redis混合认证执行流程.md](./JWT-Redis混合认证执行流程.md)
- [JWT-Redis登录功能实现教程.md](./JWT-Redis登录功能实现教程.md)
- [项目组件学习清单.md](./项目组件学习清单.md)
