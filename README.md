# Life Platform

Life Platform 是一个本地生活服务平台，覆盖店铺浏览、UGC 笔记、优惠券秒杀、社交互动、商户发券与订单核销等场景。项目采用 Spring Cloud 微服务架构，围绕用户、店铺、券订单、社交、搜索等业务域拆分服务，并通过 Gateway、Nacos、OpenFeign、Redis、RocketMQ、Sentinel 等组件支撑统一入口、跨服务协作、高频读缓存和秒杀削峰。

## 技术栈

| 类别 | 技术 |
|---|---|
| 后端 | Java 17, Spring Boot 2.3, MyBatis-Plus, JWT |
| 微服务 | Spring Cloud Gateway, Nacos, OpenFeign, Sentinel |
| 中间件 | Redis, Redisson, RocketMQ |
| 数据库 | MySQL 8.0, 按业务域分库 |
| 观测与测试 | Actuator, Prometheus, JMeter |
| 前端与部署 | Vue, Element UI, Nginx, Docker Compose |

## 服务架构

| 服务 | 端口 | 职责 |
|---|---:|---|
| Gateway | 9000 | 统一路由、JWT 鉴权、限流入口 |
| User Service | 8081 | 登录、Token 刷新、签到、用户资料 |
| Shop Service | 8082 | 店铺、店铺类型、GEO 附近店、缓存与 Bloom |
| Voucher Service | 8083 | 优惠券、秒杀、订单、支付与核销 |
| Social Service | 8084 | 笔记、关注、评论、通知 |
| Search Service | 8085 | 搜索 BFF，聚合店铺与笔记结果 |

## 核心功能

- 用户登录、JWT 双 Token、Redis 会话缓存、RBAC 角色权限。
- 店铺浏览、附近店铺、店铺详情缓存、布隆过滤器防穿透。
- UGC 笔记、点赞、关注、二级评论、消息通知。
- 优惠券发放、秒杀下单、模拟支付、商户核销、订单状态流转。
- 搜索 BFF 聚合店铺与笔记数据，支持 OpenFeign 跨服务查询。
- BitMap 签到、连续签到奖励、HyperLogLog 店铺/笔记 UV 统计。

## 项目亮点

- 基于 Gateway 统一路由、鉴权和限流入口，结合 Nacos 注册发现与 OpenFeign 服务调用，实现多业务域服务解耦协作。
- 基于 Redis 缓存、随机 TTL、空值缓存、逻辑过期和布隆过滤器治理缓存穿透、击穿与雪崩问题，并结合 GEO 支持附近店铺查询。
- 基于 Lua 脚本完成秒杀库存预扣和一人一单校验，结合 Sentinel/Gateway 限流保护入口流量，并通过 RocketMQ 异步落库削峰。
- 设计搜索 BFF 聚合店铺与笔记数据，将原串行 OpenFeign 查询优化为 CompletableFuture 并行聚合，并接入 Micrometer/Prometheus 观测搜索耗时、失败和降级次数。
- 基于 Redis BitMap 实现按月签到与连续天数计算，结合 Redisson RedLock 和 SETNX 奖励标记保证奖励发放幂等；使用 HyperLogLog 低内存统计访问 UV。

## 压测摘要

本机 JMeter 非 GUI 模式测试结果：

- mixed 混合链路：100 线程、120 秒、20 秒爬坡，整体 QPS 约 `1180.8`。
- 搜索 A/B：同等吞吐压力下，P95 从 `27ms` 降至 `19ms`，P99 从 `310ms` 降至 `198ms`。
- 秒杀专项：入口高并发请求主要被限流、频控和重复下单规则拦截；数据库最终有效订单未超过库存，验证无超卖和一人一单约束。

## 快速启动

### 一键启动

```powershell
powershell -ExecutionPolicy Bypass -File scripts/start-all.ps1
```

常用参数：

```powershell
# 中间件已运行，跳过 Docker 与编译
powershell -ExecutionPolicy Bypass -File scripts/start-all.ps1 -SkipDocker -SkipBuild

# 重启 Java 服务和 Nginx，保留 Docker 数据
powershell -ExecutionPolicy Bypass -File scripts/start-all.ps1 -Restart
```

停止服务：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/stop-micro-services.ps1
```

### 分步启动

```powershell
docker compose -f docker-compose.micro.yml up -d
mvn clean package -DskipTests
powershell -ExecutionPolicy Bypass -File scripts/start-micro-services.ps1
```

前端访问：

```text
http://localhost:8080
```

Gateway API：

```text
http://localhost:9000
```

## 测试账号

| 手机号 | 角色 | 说明 |
|---|---|---|
| 13456789011 | USER | 普通用户 |
| 13838411438 | MERCHANT | 商户 |
| 13686869696 | ADMIN | 管理员 |

默认密码：`123456`

## 自动化验证

```powershell
# Gateway 全链路冒烟
powershell -ExecutionPolicy Bypass -File scripts/http-smoke-micro.ps1

# 微服务集成测试
$env:MICRO_IT = "true"
mvn test -pl hmdp-user-service -Dtest=MicroservicesIntegrationTest

# JMeter 正式压测入口
powershell -ExecutionPolicy Bypass -File scripts/run-jmeter-load-test.ps1 -Mode mixed
```

## 仓库说明

本分支用于作品集展示，保留项目源码、前端页面、启动脚本、Docker 编排和自动化验证入口；内部 Maven 模块名、Java 包名、数据库名与服务名保持稳定，以保证项目可直接构建和运行。
