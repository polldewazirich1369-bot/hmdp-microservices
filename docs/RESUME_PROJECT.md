# 简历项目介绍 — 本地生活探店平台（hmdp）

> 可直接复制到简历；面试口述见 [MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md) 第 5 节。

---

## 使用说明

- **项目名称**建议写：**本地生活探店平台（Spring Cloud 微服务）**。
- **项目时间 / 角色**：按实际情况填写（如「2025.03–2025.05 · 个人项目 · 独立开发」）。
- **推荐**：**版本 C-精简** 可直接粘贴简历；**版本 A** 为亮点列表式（含「领域名：」与「动词起句」两套表述，择一使用）。

---

## 版本 C：场景化版（问题场景 + 技术栈 + 解决方法 + 优化结果）

**本地生活探店平台（Spring Cloud 微服务）**  
*202x.xx – 202x.xx | 个人项目 | Java 后端*

### 问题场景

本地生活探店平台，涵盖店铺浏览、UGC 笔记、优惠券领取/秒杀、社交互动与商户管理。需同时应对：**秒杀高峰**下库存扣减与订单落库压力；**多角色**（用户/商户/管理员）统一鉴权；**跨域协作**（搜索聚合店铺与笔记、下单后消息通知）；**热点读**与恶意 ID 查询带来的缓存穿透、击穿风险；以及签到激励、UV 统计、券订单核销等完整业务闭环。

### 技术栈

Java 17、Spring Boot、Spring Cloud Gateway、Nacos、OpenFeign、Sentinel、RocketMQ、Redis/Redisson、MySQL、MyBatis-Plus、JWT、Vue、Docker Compose

### 解决方法

- **微服务架构**：Gateway + 5 域服务（用户/店铺/券订单/社交/搜索），Nacos 注册发现，Feign 跨服务调用，MySQL 按域分库；search 无库 BFF 聚合搜索。
- **认证与权限**：Gateway 边缘 JWT 鉴权，双 Token + Redis 会话，RBAC 三级角色，Header 透传用户上下文。
- **店铺与读性能**：缓存四件套（穿透/击穿/雪崩/预热）+ Bloom 三域防穿透，GEO 附近店，定时 rebuild 与运维接口。
- **秒杀与订单**：Lua 原子扣库存 + 分层限流 + Sentinel，RocketMQ 异步落库，消费锁/MultiLock + DB 幂等校验；券状态机、15 分钟超时释库存，商户核销与模拟支付。
- **社交与内容**：笔记 CRUD、Feed 推模式、点赞/关注、二级评论；秒杀成功经 MQ 跨服务推送通知。
- **用户与统计**：签到 BitMap 连续奖励、RedLock 签到奖励幂等、HyperLogLog 店铺/笔记 UV；TraceId + Actuator/Prometheus 可观测。

### 优化结果

- 请求链路 Nginx → Gateway → Nacos 负载均衡 → 域服务，鉴权与路由集中治理，各域可独立部署。
- 秒杀同步路径仅 Lua 扣库存返回 orderId，写库与通知异步解耦，降低入口延迟。
- Bloom + 缓存策略拦截非法 ID、缓解热点读；RedLock 保障连续签到奖励幂等，订单链路通过消费锁、MultiLock 与 DB 校验避免重复落库。
- search BFF 串行 Feign 聚合优化为 CompletableFuture 并行聚合，本机 JMeter A/B 压测下 P95 从 27ms 降至 19ms、P99 从 310ms 降至 198ms。
- 全链路冒烟 22 项 HTTP 断言及 JUnit 集成测试通过，Docker 一键启停中间件，联调可重复验收。

---

## 版本 C-精简：四段式（约 320 字，推荐直接粘贴）

**本地生活探店平台 | Spring Cloud 微服务 | 202x.xx – 202x.xx**

**问题场景**：本地生活平台涵盖店铺、笔记、优惠券秒杀与商户管理，需应对秒杀高并发、多角色鉴权、跨域搜索与通知，以及热点读、签到与券核销等场景。

**技术栈**：Spring Boot、Spring Cloud Gateway、Nacos、OpenFeign、Sentinel、RocketMQ、Redis/Redisson、MySQL、Vue、Docker。

**解决方法**：采用 Gateway + 5 域服务与 MySQL 分库；Gateway 双 Token + RBAC 统一鉴权；Redis 缓存四件套与 Bloom 三域防穿透、GEO 附近店；Lua + Sentinel 分层限流 + RocketMQ 异步落库实现秒杀削峰；笔记 Feed/二级评论与 MQ 跨服务通知；BitMap 签到、RedLock 签到奖励幂等、HyperLogLog UV 与商户发券/核销；search BFF 通过 OpenFeign 聚合店铺和笔记，并使用 CompletableFuture 并行优化。

**优化结果**：鉴权路由集中治理，秒杀与写库解耦；缓存与锁保障幂等；本机 JMeter 搜索 A/B 压测下，P95 从 27ms 降至 19ms、P99 从 310ms 降至 198ms；冒烟 22 项 + 集成测试覆盖全链路，Docker 一键启停。

---

## 版本 A：亮点列表式（推荐「领域名：」版，约 6～7 条）

**本地生活探店平台（Spring Cloud 微服务）**  
*202x.xx – 202x.xx | 个人项目 | Java 后端*

本地生活探店平台，涵盖店铺浏览、UGC 笔记、优惠券秒杀与商户管理。采用 Gateway + 5 域服务，Nacos 注册发现、OpenFeign 跨服务调用、MySQL 按域分库。

**技术栈**：Spring Boot、Spring Cloud Gateway、Nacos、OpenFeign、Sentinel、RocketMQ、Redis/Redisson、MySQL、Vue、Docker

**项目亮点（写法一：领域名 + 做法 + 效果，版面宽时推荐）**：

- **统一鉴权与权限：** 采用 Gateway 边缘 JWT 校验 + 双 Token（Access/Refresh）与 Redis 会话，结合 RBAC 区分用户/商户/管理员，经 Header 透传用户上下文，实现下游无状态与分级接口管控。
- **店铺读性能与防穿透：** 基于 Redis 实现缓存四件套（预热、随机 TTL、逻辑过期、空值缓存），结合 Bloom 过滤店铺/笔记/券三域非法 ID，并支持 GEO 附近店与定时 rebuild，缓解穿透、击穿与雪崩风险。
- **秒杀与订单闭环：** 基于 Lua 脚本原子预扣库存与一人一单校验，结合 Gateway/Sentinel 分层限流与 RocketMQ 异步落库，配合订单状态机与超时释库存，将同步路径收敛为「扣库存 + 返回 orderId」，写库削峰解耦。
- **社交与跨服务通知：** 实现笔记 Feed、点赞、关注与二级评论；秒杀成功后由券服务发 MQ、社交服务消费并写入通知，完成跨域最终一致的消息触达。
- **签到激励、UV 与券务闭环：** 使用 Redis BitMap 按月记录用户签到并计算连续天数，连续 7 天触发积分奖励，配合 RedLock 与奖励键 `SETNX` 保证奖励幂等；基于 HyperLogLog 统计店铺/笔记 UV，商户侧支持发券、支付后核销与订单状态流转，形成券务闭环。
- **搜索聚合与性能优化：** 设计无库 search BFF，通过 OpenFeign 聚合店铺与笔记搜索结果，并将 shop/blog 串行查询优化为 CompletableFuture 并行聚合；接入 Micrometer/Prometheus 统计搜索耗时、失败和降级次数，本机 JMeter A/B 压测下 P95 从 27ms 降至 19ms、P99 从 310ms 降至 198ms。
- **工程化验收（篇幅紧可删）：** 编写 Gateway 全链路冒烟脚本与 `MICRO_IT` 集成测试，覆盖健康检查、鉴权、搜索、商户发券、秒杀下单、MQ 通知等链路；Docker Compose 一键启停中间件，保障微服务联调可重复验收。

**项目亮点（写法二：采用/基于起句，版面紧时 6 条）**：

- 采用 **Gateway 统一鉴权**，结合双 Token、Redis 会话与 RBAC 三级角色，解决多服务重复验签问题，并支持密码登录与商户/管理员分级权限。
- 基于 **Redis 缓存四件套 + Bloom 三域过滤器** 治理热点读与恶意 ID 查询，配合 GEO 附近店、启动预热与定时 rebuild，降低缓存穿透、击穿与雪崩对店铺域的影响。
- 基于 **Lua 原子扣库存** 与 **Sentinel 入口/资源双层限流**，结合 **RocketMQ** 将订单异步落库，实现秒杀削峰，并通过状态机与超时任务释放未支付库存，避免超卖。
- 实现笔记 **Feed、点赞、关注、二级评论** 等社交能力；下单成功后经 **MQ 事件** 驱动社交服务推送通知，完成券域与社交域解耦协作。
- 采用 **BitMap** 记录按月签到并计算连续天数，连续 7 天发放积分时通过 **RedLock + SETNX 奖励键** 保证幂等；利用 **HyperLogLog** 低内存统计店铺/笔记 UV，商户端完成发券、支付后核销与订单状态流转。
- 设计独立 **search BFF**，通过 OpenFeign 聚合店铺与笔记数据，并用 **CompletableFuture** 将串行查询优化为并行聚合；本机 JMeter A/B 压测下 P95 从 27ms 降至 19ms、P99 从 310ms 降至 198ms，配套 HTTP 冒烟与集成测试提升交付可信度。

---

## 一行式摘要（约 50 字）

Spring Cloud 本地生活探店平台：Gateway 鉴权、Lua+MQ 秒杀、缓存/Bloom/锁、社交 Feed、签到 UV、MySQL 分库与自动化验收。

---

## 写法建议

| 建议 | 原因 |
|------|------|
| 亮点用「动词 + 机制 + 效果」长句，避免纯关键词并列 | 与常见简历范例一致，读起来更通顺、信息量更高 |
| 亮点用「采用/基于/结合」+ 具体技术 + 解决的问题 | 比空泛「负责后端开发」更有信息量 |
| 不写未压测的 QPS/TPS 数字 | 项目未提供生产级性能指标 |
| 简历 bullet 与 [MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md) 5/15 分钟口述脚本保持一致 | 便于面试展开 |

---

## 面试开场一句话

「浏览器经 Nginx 访问 Gateway，Gateway 鉴权后通过 Nacos 负载均衡到五个域服务；秒杀在券服务内 Lua 扣库存后发 MQ 异步落库，社交服务消费后推送通知；平台同时支持笔记社交、签到激励与商户核销。」

---

## 面试拷打（对齐版本 A）

见 [RESUME_INTERVIEW_GRILL.md](./RESUME_INTERVIEW_GRILL.md) — 49 题递进式追问 + **口语化**参考答案，按项目亮点分章。
