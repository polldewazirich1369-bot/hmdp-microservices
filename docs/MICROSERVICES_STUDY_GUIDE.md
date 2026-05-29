# hmdp 微服务 — 学习导航与面试准备

> **目标读者**：已了解 Spring Boot 基础，希望系统学习本项目微服务版本并用于简历/面试。  
> **预计总时长**：7–10 天（每天 1–2 小时）  
> **默认部署形态**：Nginx:8080 → Gateway:9000 → 5 个业务服务 + Nacos / Redis / MySQL / RocketMQ

---

## 0. 本地启动与停止

> 更完整的端口表见 [README.md](../README.md)；架构说明见 [MICROSERVICES.md](./MICROSERVICES.md) 第 10 节。

### 0.1 环境要求

| 依赖 | 版本/说明 |
|------|-----------|
| JDK | 17 |
| Maven | 3.6+ |
| Docker Desktop | 用于 Nacos / MySQL / Redis×3 / RocketMQ / Sentinel |

### 0.2 首次启动（约 5–10 分钟）

在仓库根目录 `hmdp/` 下执行：

```powershell
# 1. 中间件（Nacos 8848、MySQL 3307、Redis×3、RocketMQ、Sentinel 8858）
docker compose -f docker-compose.micro.yml up -d

# 2. 等待 Nacos 就绪后编译（首次或改代码后）
mvn clean package -DskipTests

# 3. 启动 5 个业务服务 + Gateway（8081–8085、9000）
powershell -ExecutionPolicy Bypass -File scripts/start-micro-services.ps1

# 4. 前端 Nginx（8080，/api 反代 Gateway）
cd nginx-1.18.0
.\nginx.exe
cd ..
```

**首次数据库**：Docker 会初始化 legacy 库 `hmdp`；微服务运行时分库需执行 `sql/micro/` 下脚本（详见 [MICROSERVICES_DATA_FEIGN.md](./MICROSERVICES_DATA_FEIGN.md)）。

### 0.3 验证是否启动成功

| 检查项 | 地址 |
|--------|------|
| 前端 | http://localhost:8080 |
| Gateway 健康 | http://localhost:9000/actuator/health |
| Nacos 控制台 | http://localhost:8848/nacos （nacos/nacos） |
| 冒烟脚本 | `powershell -ExecutionPolicy Bypass -File scripts/http-smoke-micro.ps1` |

密码登录：`13456789011` / `123456`。

### 0.4 停止全套环境

```powershell
powershell -ExecutionPolicy Bypass -File scripts/stop-micro-services.ps1
```

脚本会依次：停止 Nginx → 结束 8081–8085 与 9000 上的 Java 进程 → `docker compose down` 关闭中间件。

---

## 1. 项目一句话

**黑马点评（hmdp）** 是一个本地生活探店平台：用户浏览店铺与笔记、领券秒杀、社交互动；商户发券与管理店铺。原版为教学单体，本仓库已演进为 **Spring Cloud 微服务**，保留 Bloom、缓存四件套、Lua 秒杀等亮点，并增加 Gateway 边缘鉴权、Feign、Sentinel、RocketMQ、MySQL 分库。

---

## 2. 技术栈速查

| 类别 | 技术 | 在本项目中的作用 |
|------|------|------------------|
| 注册发现 | Nacos 8848 | 服务注册，`lb://` 负载均衡 |
| 网关 | Spring Cloud Gateway 9000 | 路由、JWT 鉴权、Sentinel 入口限流 |
| 远程调用 | OpenFeign（`hmdp-api`） | social/search 调 user/shop/blog internal API |
| 限流熔断 | Sentinel 8858 | Gateway 路由 QPS + 秒杀接口资源限流 |
| 消息 | RocketMQ 9876/10911 | 秒杀订单异步落库、跨服务通知 |
| 缓存/锁 | Redis×3 + Redisson | 会话、秒杀库存、RedLock、Bloom |
| 持久化 | MySQL 3307 四库 | 按域分库，无外键 |
| 公共能力 | `hmdp-common` | JWT、UserContextFilter、分布式锁、CacheClient |
| 契约 | `hmdp-api` | Feign Client、MQ Topic、事件 DTO |
| 前端 | Vue + Nginx 8080 | 静态页，`/api` 反代 Gateway |

---

## 3. 文档索引

| 文档 | 内容 | 建议阅读时机 |
|------|------|--------------|
| [MICROSERVICES.md](./MICROSERVICES.md) | 架构速览、路由表、设计决策 | 第 1 天 |
| [MICROSERVICES_AUTH.md](./MICROSERVICES_AUTH.md) | Gateway 鉴权、双 Token、RBAC | 第 2–3 天 |
| [MICROSERVICES_DATA_FEIGN.md](./MICROSERVICES_DATA_FEIGN.md) | 分库、Feign、search BFF | 第 4–5 天 |
| [MICROSERVICES_SECKILL.md](./MICROSERVICES_SECKILL.md) | Lua + RocketMQ 秒杀全链路 | 第 5–6 天 |
| [MICROSERVICES_VS_MONOLITH.md](./MICROSERVICES_VS_MONOLITH.md) | 单体 vs 微服务对照 | 面试前 1 天 |
| [MICROSERVICES_INTERVIEW_QA.md](./MICROSERVICES_INTERVIEW_QA.md) | 面试题集（30+） | 面试前反复口述 |
| [MICROSERVICES_MODULE_CHECKLIST.md](./MICROSERVICES_MODULE_CHECKLIST.md) | 按模块勾选源码 | 全程配合 |
| [RESUME_PROJECT.md](./RESUME_PROJECT.md) | **简历项目介绍**（精简/标准版） | 写简历时 |
| [BLOOM_FILTER_GUIDE.md](./BLOOM_FILTER_GUIDE.md) | 布隆过滤器 | 阶段 2 |
| [DISTRIBUTED_LOCK_GUIDE.md](./DISTRIBUTED_LOCK_GUIDE.md) | 八种锁 + RedLock | 阶段 2 |
| [MANUAL_TEST.md](./MANUAL_TEST.md) | 手动验收（API 基址已标注微服务） | 每阶段结束 |

> Legacy 单体学习材料：[FEATURE_LEARNING_GUIDE.md](./FEATURE_LEARNING_GUIDE.md)、[ARCHITECTURE.md](../ARCHITECTURE.md) — 路径指向 `hm-dianping`，与微服务实现对照阅读即可。

---

## 4. 推荐学习路径

### 阶段 1：跑通环境与请求链路（约 2 天）

**目标**：能启动全套服务，理解一次 HTTP 请求如何穿过 Nginx → Gateway → 业务服务。

1. 按上文 **§0 本地启动与停止** 或 [README.md](../README.md) 启动全套环境。
2. 阅读 [MICROSERVICES.md](./MICROSERVICES.md) 架构图与路由表。
3. 浏览器访问 `http://localhost:8080`，用密码登录 `13456789011` / `123456`。
4. 用 curl 或 Postman 对比：
   - `http://127.0.0.1:9000/shop-type/list`（Gateway）
   - `http://127.0.0.1:8080/api/shop-type/list`（Nginx 反代）
5. 运行冒烟脚本验证：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/http-smoke-micro.ps1
```

**自检**：能画出 Nginx → Gateway → Nacos `lb://` → 808x 的路径。

---

### 阶段 2：认证、缓存、Bloom、分布式锁（约 3 天）

**目标**：讲清「谁登录、谁有权、缓存如何防穿透、锁用在哪」。

1. 精读 [MICROSERVICES_AUTH.md](./MICROSERVICES_AUTH.md)，对照 `GatewayAuthGlobalFilter`、`UserContextFilter`。
2. 店铺域：读 `hmdp-shop-service` 的 `ShopServiceImpl`、`CacheClient`（common）。
3. 读 [BLOOM_FILTER_GUIDE.md](./BLOOM_FILTER_GUIDE.md)，在 shop/social/voucher 各找 `BloomFilterManager`。
4. 读 [DISTRIBUTED_LOCK_GUIDE.md](./DISTRIBUTED_LOCK_GUIDE.md)，对照签到 RedLock、订单消费锁。
5. 在 [MICROSERVICES_MODULE_CHECKLIST.md](./MICROSERVICES_MODULE_CHECKLIST.md) 勾选 gateway + user + shop + common。

**自检**：能口述双 Token 流程；能说明 Bloom 在秒杀前的作用。

---

### 阶段 3：秒杀 MQ、Feign BFF、Sentinel、分库（约 3–5 天）

**目标**：讲清高并发秒杀与跨服务协作，这是面试核心亮点。

1. 精读 [MICROSERVICES_SECKILL.md](./MICROSERVICES_SECKILL.md)，跟完 Lua → MQ → 落库 → 通知。
2. 读 [MICROSERVICES_DATA_FEIGN.md](./MICROSERVICES_DATA_FEIGN.md)，理解四库与 Feign internal API。
3. 打开 Sentinel Dashboard `http://127.0.0.1:8858`，观察 Gateway 路由规则。
4. 运行集成测试：

```powershell
$env:MICRO_IT = "true"
mvn test -pl hmdp-user-service -am -Dtest=MicroservicesIntegrationTest -DfailIfNoTests=false
```

5. 阅读 [MICROSERVICES_VS_MONOLITH.md](./MICROSERVICES_VS_MONOLITH.md) + [MICROSERVICES_INTERVIEW_QA.md](./MICROSERVICES_INTERVIEW_QA.md)。

**自检**：能在白板上画秒杀时序图；能解释为何用 RocketMQ 而不是 Redis Stream。

---

## 5. 面试演示脚本

### 5.1 五分钟版（架构概述）

1. **业务**：本地生活探店，用户看店/笔记/领券秒杀，商户发券管店。
2. **架构**：前端 Nginx 8080，`/api` 到 Gateway 9000，经 Nacos 发现转发到 5 个服务（8081–8085）。
3. **数据**：MySQL 按域分四库；Redis 做会话、秒杀库存、Bloom；RocketMQ 做秒杀异步落库和通知。
4. **亮点**：Gateway 统一 JWT 鉴权；Lua 原子扣库存 + MQ 最终一致；Sentinel 限流；RedLock 三节点；Bloom 防穿透。
5. **与单体区别**：认证收敛边缘、Stream 改 MQ、单库改分库 — 详见对照文档。

### 5.2 十五分钟版（带演示）

| 步骤 | 操作 | 讲解要点 |
|------|------|----------|
| 1 | 打开 Nacos 8848 服务列表 | 6 个实例注册 |
| 2 | `POST /user/login` 密码登录 | 双 Token + Redis `login:token:{jti}` |
| 3 | `GET /user/me` 带 authorization | Gateway 验 JWT → 注入 X-User-Id |
| 4 | `GET /shop/1` vs `/shop/99999` | Bloom 拦截假 id |
| 5 | 商户发秒杀券 + 用户秒杀 | Lua 扣库存 → MQ → 订单可查 → notify 未读+1 |
| 6 | `GET /search?q=tea` | search BFF Feign 聚合 shop + blog |
| 7 | 可选：跑 `http-smoke-micro.ps1` | 自动化覆盖 22 项断言 |

### 5.3 面试前 Checklist

- [ ] 能不看文档说出 5 个服务职责与端口
- [ ] 能画 Gateway 鉴权流程（白名单 / JWT / Header 透传）
- [ ] 能画秒杀全链路（至少 6 步）
- [ ] 能答「为什么拆服务」「为什么不用 Seata」
- [ ] 能答「分库后 shopId 怎么保证有效」（应用层 + 下单时校验）
- [ ] 知道 legacy 单体位置及差异（诚实不夸大）

---

## 6. 测试账号与 API 基址

| 手机号 | 角色 | 密码（开发） |
|--------|------|--------------|
| 13456789011 | USER | 123456 |
| 13838411438 | MERCHANT | 123456 |
| 13686869696 | ADMIN | 123456 |

| 用途 | 基址 |
|------|------|
| 前端 | http://localhost:8080 |
| API（推荐，与前端一致） | http://localhost:8080/api |
| Gateway 直连 | http://localhost:9000 |
| 各服务 Knife4j | http://localhost:8081/doc.html … 8085/doc.html |

---

## 7. 常见问题（学习向）

**Q：应该先学单体还是微服务？**  
A：以微服务为主线；遇到具体业务逻辑时对照 `hm-dianping` 同名类，差异主要在鉴权入口与秒杀异步组件。

**Q：local 的 `dev` profile 连哪个库？**  
A：各服务 `application-dev.yaml` 已指向分库（如 `hmdp_voucher`）。勿与 Docker 初始化的 legacy 库 `hmdp` 混淆 — 见 [MICROSERVICES_DATA_FEIGN.md](./MICROSERVICES_DATA_FEIGN.md)。

**Q：文档与代码不一致怎么办？**  
A：以代码与 `scripts/http-smoke-micro.ps1` 为准；本项目持续演进，面试答「当前实现 + 可改进点」更加分。
