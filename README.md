# hmdp — 黑马点评（魔改版）

本地生活探店平台，基于原版教学项目演进为 **Spring Cloud 微服务架构**，适合作为简历项目。

## 技术栈

| 类别 | 技术 |
|------|------|
| 微服务 | Nacos、Spring Cloud Gateway、OpenFeign、Sentinel |
| 后端 | Spring Boot 2.3、MyBatis-Plus、JWT |
| 缓存/中间件 | Redis、Redisson（RedLock）、RocketMQ |
| 数据库 | MySQL 8.0（分库） |
| 文档/监控 | Knife4j、Actuator、Prometheus |
| 前端 | Vue + Element + Nginx |

> 微服务秒杀异步落库使用 **RocketMQ**；legacy 单体 `hm-dianping` 仍使用 Redis Stream（已 deprecated）。

## 快速启动（微服务 — 默认）

详见 [docs/MICROSERVICES.md](docs/MICROSERVICES.md)。

**推荐：一键启动**

```powershell
cd hmdp
powershell -ExecutionPolicy Bypass -File scripts/start-all.ps1
```

常用参数：

```powershell
# 中间件已运行，跳过 Docker 与编译
powershell -ExecutionPolicy Bypass -File scripts/start-all.ps1 -SkipDocker -SkipBuild

# 重启 Java + Nginx，保留 Docker 数据
powershell -ExecutionPolicy Bypass -File scripts/start-all.ps1 -Restart
```

停止全套环境：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/stop-micro-services.ps1
```

**分步启动（排障用）**

```bash
cd hmdp

# 1. 全套中间件（Nacos / Sentinel / RocketMQ / MySQL / Redis×3）
docker compose -f docker-compose.micro.yml up -d

# 2. 编译
mvn clean package -DskipTests

# 3. 启动服务（Nacos 就绪后）
powershell -ExecutionPolicy Bypass -File scripts/start-micro-services.ps1

# 4. 前端 Nginx（/api → Gateway:9000）
cd nginx-1.18.0 && nginx.exe
```

| 组件 | 端口 |
|------|------|
| Nginx | 8080 |
| Gateway | 9000 |
| user / shop / voucher / social / search | 8081–8085 |
| Nacos | 8848 |
| MySQL | 3307 |
| Redis ×3 | 16379–16381 |

访问：`http://localhost:8080`（前端） / `http://localhost:9000/shop-type/list`（API）

## 全面自动化测试

```powershell
cd hmdp/scripts
# 完整微服务验收（Docker + 编译 + 启服务 + Gateway 冒烟 + MQ 秒杀 E2E + RedLock）
powershell -ExecutionPolicy Bypass -File .\verify-micro-full.ps1

# 基础设施已就绪时跳过 Docker/编译
powershell -ExecutionPolicy Bypass -File .\verify-micro-full.ps1 -SkipDocker -SkipBuild

# 附加跑 legacy 单体 MockMvc（可选对照）
powershell -ExecutionPolicy Bypass -File .\verify-micro-full.ps1 -SkipDocker -SkipBuild -IncludeLegacy
```

Gateway 冒烟脚本单独运行（需服务已启动）：

```powershell
powershell -ExecutionPolicy Bypass -File .\http-smoke-micro.ps1
```

JUnit 微服务集成测试（需 Gateway + 全套服务运行）：

```powershell
$env:MICRO_IT = "true"
mvn test -pl hmdp-user-service -Dtest=MicroservicesIntegrationTest
```

## Legacy 单体（deprecated）

[`hm-dianping`](hm-dianping/pom.xml) 为迁移对照用单体，**不再作为默认部署**：

```bash
docker compose up -d          # 仅 MySQL + Redis + 单体镜像
cd hm-dianping && mvn spring-boot:run
```

单体自动化测试：`mvn test -pl hm-dianping -am`

## 测试账号

| 手机号 | 角色 | 权限 |
|--------|------|------|
| 13686869696 | ADMIN | 全部写操作 |
| 13838411438 | MERCHANT | 店铺/优惠券/上传 |
| 13456789011 | USER | 普通用户 |

验证码：调用 `/user/code` 后从 Redis `login:code:{phone}` 读取（开发环境）。

## 核心亮点

- JWT + Redis 双 Token（Access 15min + Refresh 7d 自动续期）
- 秒杀 Lua 预扣 + **RocketMQ** 异步落库 + 通知事件
- 企业级分布式锁（八种锁 + RedLock 三节点，见 [DISTRIBUTED_LOCK_GUIDE.md](docs/DISTRIBUTED_LOCK_GUIDE.md)）
- 缓存穿透/击穿/雪崩 + Bloom Filter + HyperLogLog UV
- RBAC（USER / MERCHANT / ADMIN）、Feign + Sentinel 限流熔断

## 文档

### 学习 & 面试（微服务 — 推荐）

- [docs/MICROSERVICES_STUDY_GUIDE.md](docs/MICROSERVICES_STUDY_GUIDE.md) — **总导航**：学习路径、面试演示脚本
- [docs/MICROSERVICES.md](docs/MICROSERVICES.md) — 架构速览
- [docs/MICROSERVICES_AUTH.md](docs/MICROSERVICES_AUTH.md) — Gateway 鉴权
- [docs/MICROSERVICES_SECKILL.md](docs/MICROSERVICES_SECKILL.md) — 秒杀 + RocketMQ
- [docs/MICROSERVICES_DATA_FEIGN.md](docs/MICROSERVICES_DATA_FEIGN.md) — 分库 + Feign + BFF
- [docs/MICROSERVICES_VS_MONOLITH.md](docs/MICROSERVICES_VS_MONOLITH.md) — 单体对照
- [docs/MICROSERVICES_INTERVIEW_QA.md](docs/MICROSERVICES_INTERVIEW_QA.md) — 面试题集
- [docs/MICROSERVICES_MODULE_CHECKLIST.md](docs/MICROSERVICES_MODULE_CHECKLIST.md) — 源码勾选清单
- [docs/RESUME_PROJECT.md](docs/RESUME_PROJECT.md) — **简历项目介绍**（精简/标准版）

### 专题 & 测试

- [docs/DISTRIBUTED_LOCK_GUIDE.md](docs/DISTRIBUTED_LOCK_GUIDE.md) — 分布式锁
- [docs/BLOOM_FILTER_GUIDE.md](docs/BLOOM_FILTER_GUIDE.md) — 布隆过滤器
- [docs/MANUAL_TEST.md](docs/MANUAL_TEST.md) — 手动测试（含微服务 API 基址）
- [docs/LOAD_TEST.md](docs/LOAD_TEST.md) — 秒杀压测
- [ARCHITECTURE.md](ARCHITECTURE.md) — legacy 单体架构说明
