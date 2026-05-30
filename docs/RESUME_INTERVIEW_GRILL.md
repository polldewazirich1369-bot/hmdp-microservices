# 简历版本 A — 面试官拷打题集（口语版）

> **对齐**：[RESUME_PROJECT.md](./RESUME_PROJECT.md) 版本 A 六条亮点 + 技术栈  
> **用法**：下面 **口述参考** 按面试说话方式写，可直接照着练；技术名词保留，句子尽量短、像跟人讲  
> **关联**：架构深读见 [MICROSERVICES_INTERVIEW_QA.md](./MICROSERVICES_INTERVIEW_QA.md)

---

## 第 0 章：项目总览拷打（6 题）

### Q0.1 用 2 分钟介绍这个项目

**面试官意图**：考察表达结构、是否真做过。

**口述参考（约 30 秒）**：这个项目就是一个本地生活探店平台，用户能看店、刷笔记、领券秒杀，商户这边可以发券、管店、核销。架构上我用的是 Spring Cloud：前端走 Nginx，后面是 Gateway，再往下拆成五个业务服务，Nacos 做注册发现，跨服务用 Feign，数据库按域分了四个库。比较有代表性的几块是：Gateway 统一鉴权、Lua 加 RocketMQ 做秒杀、缓存加 Bloom 防穿透，还有 RedLock 保证幂等。

**深挖追问链**：
1. 五个服务分别做什么？ → **答**：user 管登录签到这些；shop 管店铺、GEO、缓存；voucher 管券、秒杀、订单；social 管笔记、关注、通知；search 比较特殊，自己不连库，专门做搜索聚合。
2. 为什么 search 没有数据库？ → **答**：它就是个 BFF，只负责把 shop 和 social 的数据 Feign 过来拼一下，以后要上 ES 的话，改这一个服务就行，不用动别的。

**本项目实现**：端口表见 [MICROSERVICES.md](./MICROSERVICES.md) §2  
**可主动提的 trade-off**：search 当前内存/SQL LIKE 聚合，非 ES，数据量大需升级。

---

### Q0.2 一次 HTTP 请求怎么穿过你的系统？

**面试官意图**：链路是否清晰。

**口述参考（约 30 秒）**：可以这么理解：浏览器打到 Nginx 8080，走 `/api` 反代到 Gateway 9000，Gateway 根据路径把请求转到对应服务，比如 `/shop/**` 就去 shop-service，这块是 Nacos 做 `lb://` 负载均衡。到了业务服务之后，该查 MySQL 查 MySQL，该走 Redis 走 Redis，需要跨域就 Feign，秒杀落库那种就走 RocketMQ。

**深挖追问链**：
1. Gateway 路由怎么配？ → **答**：在 Gateway 的 `application.yml` 里配，比如 `/user/**` 指到 user-service，`/shop/**` 指到 shop-service，跟 README 里那张路由表是对上的。
2. 下游怎么知道当前用户？ → **答**：Gateway 先把 JWT 验完，把用户 id、角色这些塞进 Header，比如 `X-User-Id`；业务服务里有个 `UserContextFilter`，读到 Header 后放进 `UserHolder`，Controller 里就直接用了。

**本项目实现**：`hmdp-gateway/.../application.yml`、`GatewayAuthGlobalFilter`、`UserContextFilter`  
**可主动提的 trade-off**：Gateway 是 Reactive，Servlet Filter 用 `@ConditionalOnWebApplication(SERVLET)` 避免误加载。

---

### Q0.3 为什么用 Nacos？和 Eureka 比呢？

**面试官意图**：注册发现选型。

**口述参考（约 30 秒）**：我用 Nacos 主要是因为整个栈是 Spring Cloud Alibaba，注册发现、配置都能一块儿用。Gateway 转发时用 `lb://服务名`，由客户端做负载均衡，服务启动后注册上去就行。

**深挖追问链**：
1. 服务怎么注册？ → **答**：每个服务配好 `spring.application.name`，连上 Nacos 就自动注册了，控制台里能看到 Gateway 加五个业务服务，一共六个实例。
2. 本地怎么验证？ → **答**：浏览器打开 8848 的 Nacos 控制台，或者跑 `start-micro-services.ps1`，脚本里会等 Nacos 起来再启 jar。

**本项目实现**：各服务 `application.yml` 中 Nacos 地址  
**可主动提的 trade-off**：生产需集群 Nacos，本地单节点够用。

---

### Q0.4 MySQL 怎么分库的？跨库 shopId 怎么保证有效？

**面试官意图**：分库后一致性认知。

**口述参考（约 30 秒）**：库是按业务域拆的，四个库：`hmdp_user`、`hmdp_shop`、`hmdp_voucher`、`hmdp_social`，库和库之间没有外键。比如订单表里的 shopId，只是存个 ID，下单或展示的时候，在应用层用 Feign 调 shop 或者自己做校验，看这家店还在不在。

**深挖追问链**：
1. 为什么不跨库 JOIN？ → **答**：拆服务就是为了各管各的库，一个服务只连自己的库。要聚合数据的话，要么 BFF 调多个服务，要么前端分两次请求。
2. 删店铺后订单怎么办？ → **答**：一般会软删，展示层做容错；真要严格一致可以发领域事件，我这个项目偏教学，面试里我会主动说这块还能加强。

**本项目实现**：`sql/micro/00_create_databases.sql`、`MICROSERVICES_DATA_FEIGN.md`  
**可主动提的 trade-off**：无 Seata，接受最终一致 + 业务校验。

---

### Q0.5 OpenFeign 在项目里解决什么问题？

**面试官意图**：何时该 Feign。

**口述参考（约 30 秒）**：Feign 主要解决跨服务读的问题。比如 search 要搜店铺名和笔记，就 Feign 调 shop、social 的 internal 接口；social 有时候也要补用户信息，就调 user。接口定义都放在 `hmdp-api` 模块里，还配了 Fallback，下游挂了不至于把整个搜索拖死。

**深挖追问链**：
1. internal API 怎么鉴权？ → **答**：现在 Gateway 对 `/internal/**` 是白名单，相当于内网信任；我自己也知道这不够安全，生产应该加 Internal Token 或者 mTLS。
2. Feign 超时/失败？ → **答**：FallbackFactory 里会兜一下，返回空列表或者 fail，search 至少还能返回另一半结果。

**本项目实现**：`hmdp-api/.../ShopFeignClient`、`BlogFeignClient`、`UserFeignClient`  
**可主动提的 trade-off**：同步 Feign 增加 RT，高 QPS 搜索应改 ES + 缓存。

---

### Q0.6 Docker 在项目里扮演什么角色？

**面试官意图**：本地环境与中间件。

**口述参考（约 30 秒）**：中间件我基本都用 Docker Compose 拉起来，Nacos、MySQL、三个 Redis、RocketMQ、Sentinel 都在 `docker-compose.micro.yml` 里。六个 Java 服务是本地 `java -jar`，也有脚本一键启。

**深挖追问链**：
1. 为什么 Redis 要三个？ → **答**：因为 RedLock 要三个独立节点，本地用三个容器，端口 16379 到 16381。
2. RocketMQ 本地有什么坑？ → **答**：broker 的 `brokerIP1` 必须设成 `127.0.0.1`，不然宿主机上的 Java 连不上，我踩过这个坑。

**本项目实现**：`docker-compose.micro.yml`、`rocketmq/broker.conf`  
**可主动提的 trade-off**：生产应用 K8s，compose 仅开发验收。

**本章自检**：能否画出 Nginx→Gateway→5 服务？能否说出四库名？

---

## 第 1 章：双 Token + RBAC（8 题）

### Q1.1 为什么 JWT 还要 Redis？双 Token 怎么设计？

**面试官意图**：混合认证是否理解。

**口述参考（约 30 秒）**：单纯 JWT 有个问题，服务端很难主动让它失效，比如用户登出、封号。所以我用 JWT 加 Redis 一起做：JWT 里带 jti，Redis 里存 `login:token:{jti}` 对应会话。Access Token 15 分钟，Refresh Token 7 天只放 Redis，快过期了用 Refresh 换一对新的。

**深挖追问链**：
1. Access Token 里有什么？ → **答**：主要是 userId、jti 这些，Gateway 验签之后拿 jti 去 Redis 把用户信息捞出来。
2. 为什么 Refresh 不用 JWT？ → **答**：Refresh 只放 Redis 里，不往客户端塞太多信息，泄露面小一点；轮换的时候把旧的 jti 删掉就行。

**本项目实现**：`AuthTokenService.issueTokenPair`、`hmdp-common/.../JwtUtil`  
**可主动提的 trade-off**：Redis 单点会话；集群需 Redis 高可用。

---

### Q1.2 微服务里谁验 JWT？Gateway 具体怎么做？

**面试官意图**：边缘鉴权 vs 下游信任。

**口述参考（约 30 秒）**：JWT 只在 Gateway 验一遍就行，业务服务不再重复验签。Gateway 里有个 `GatewayAuthGlobalFilter`：先看是不是白名单，不是的话解析 JWT，去 Redis 查 jti，然后把用户 id、角色这些写到 Header 里再转发。

**深挖追问链**：
1. 下游还验 JWT 吗？ → **答**：不验了，下游的 `UserContextFilter` 只负责读 Header，塞进 `UserHolder`。
2. 公开路径有哪些？ → **答**：登录、验证码、店铺券笔记的公开读、搜索 `/search/**` 这些，`GatewayPublicPathMatcher` 里维护。

**本项目实现**：`GatewayAuthGlobalFilter`、`GatewayPublicPathMatcher`、`GatewayHeaders`  
**可主动提的 trade-off**：内网需防 Header 伪造，生产应 mTLS 或仅 Gateway 可达。

---

### Q1.3 RBAC 三级角色怎么落地？

**面试官意图**：权限模型。

**口述参考（约 30 秒）**：角色分三档：USER 普通用户，MERCHANT 商户可以发券管店核销，ADMIN 管理员写操作都能做。实现上就是 `@RequireRole` 注解加 `RoleInterceptor`，从 `UserHolder` 里拿当前角色，不对就直接拦。

**深挖追问链**：
1. 商户能删别人的店吗？ → **答**：光角色不够，业务里还会校验这家店是不是你的，看 shop 归属的 userId。
2. 没登录访问写接口？ → **答**：Gateway 那边没有 Token 就直接 401 了，到不了业务层。

**本项目实现**：`hmdp-common/.../RequireRole`、`各服务 RoleInterceptor`  
**可主动提的 trade-off**：细粒度 ABAC 未做，可按 resourceId 扩展。

---

### Q1.4 密码登录和验证码登录区别？

**面试官意图**：登录入口。

**口述参考（约 30 秒）**：登录接口 `POST /user/login` 两种都行：手机号加密码，或者手机号加验证码。密码在库里是 BCrypt 存的；验证码在 Redis 里 `login:code:{phone}`，开发环境可以从 Redis 里读出来测。

**深挖追问链**：
1. 密码存在哪？ → **答**：user 表里，加密存的，不会明文。
2. 验证码防刷？ → **答**：发了验证码接口会用 `RateLimitHelper` 做频率限制。

**本项目实现**：`UserServiceImpl.login`、`UserController`  
**可主动提的 trade-off**：SmsSender 可插拔 Mock/阿里云。

---

### Q1.5 Refresh Token 流程口述

**面试官意图**：续期安全。

**口述参考（约 30 秒）**：Access Token 过期了，前端调 `POST /user/refresh`，把 Refresh Token 带上；服务端去 Redis 查，没问题就删掉旧的 access jti，再签发全新的一对 Token。

**深挖追问链**：
1. Refresh 被盗怎么办？ → **答**：靠轮换加 7 天 TTL；还可以加设备绑定，我这边没做但可以提。
2. 登出做什么？ → **答**：把 `login:token:{jti}` 和 `login:refresh:{token}` 都从 Redis 删掉。

**本项目实现**：`AuthTokenService.refresh`、`UserServiceImpl.logout`  
**可主动提的 trade-off**：前端 axios 拦截器自动 refresh 见 `common.js`。

---

### Q1.6 Gateway 是 Reactive，鉴权为什么还能用 Redis？

**面试官意图**：WebFlux 与阻塞 IO。

**口述参考（约 30 秒）**：Gateway 是 WebFlux 那套，但 Redis 照样能调，要么走 Reactive 客户端，要么阻塞调用包一层。另外 Gateway 不会加载 Servlet 那套 `UserContextFilter`，所以 common 里加了条件注解，只在 Servlet 服务里生效。

**深挖追问链**：
1. 为什么 Gateway 扫描包要收窄？ → **答**：要是不收窄，会把 `com.hmdp.filter`、锁配置这些 Servlet Bean 扫进来，Gateway 启动会挂。
2. 下游 Filter 条件？ → **答**：`@ConditionalOnWebApplication(SERVLET)`，只有传统 Spring MVC 服务才加载。

**本项目实现**：`GatewayApplication` scanBasePackages、`UserContextFilter`  
**可主动提的 trade-off**：高并发 Gateway 应用 Lettuce Reactive 更优。

---

### Q1.7 Header 契约有哪些？TraceId 呢？

**面试官意图**：可观测与上下文传递。

**口述参考（约 30 秒）**：Gateway 往下游透传的用户 Header 有：`X-User-Id`、`X-User-Role`、`X-User-Nick`、`X-User-Icon`。链路追踪用 `X-Trace-Id`，Gateway 的 `TraceIdGlobalFilter` 和业务侧的 `TraceIdFilter` 负责生成或一路传下去。

**深挖追问链**：
1. 日志怎么关联？ → **答**：打到 MDC 里，排障的时候 grep 一个 traceId 就能把整条链路的日志串起来。
2. Internal Token 常量？ → **答**：`GatewayHeaders` 里预留了 internal 的值，以后可以给 internal 接口加固。

**本项目实现**：`GatewayHeaders`、`TraceIdFilter`  
**可主动提的 trade-off**：生产接 SkyWalking/Zipkin。

---

### Q1.8 `/internal/**` 安全吗？

**面试官意图**：诚实度。

**口述参考（约 30 秒）**：说实话，现在 `/internal/**` 在 Gateway 是白名单，Feign 调 internal 也不带用户 JWT，靠内网信任。面试里我会主动说：生产一定要加 Internal Token 校验或者 mTLS，不然 internal 暴露出去很危险。

**深挖追问链**：
1. 若 internal 暴露公网？ → **答**：别人可以枚举 ID 调 internal，必须加鉴权，或者用网络策略只允许集群内访问。
2. 为什么还需要 internal？ → **答**：search、social 要聚合别的域的数据，走 internal 接口，不一定经过 Gateway 的用户态。

**本项目实现**：`GatewayPublicPathMatcher`、`InternalShopController` 等  
**可主动提的 trade-off**：简历可写「已知风险 + 改进方案」。

**本章自检**：能否画登录→带 Token 请求→Gateway 注入 Header 时序？

---

## 第 2 章：缓存四件套 + Bloom + GEO（8 题）

### Q2.1 缓存穿透、击穿、雪崩分别怎么解决？

**面试官意图**：缓存经典三问。

**口述参考（约 30 秒）**：穿透的话，我用空值缓存加 Bloom 挡假 ID；击穿用逻辑过期，热点 key 过期了异步重建，别的请求还能拿旧值；雪崩靠 TTL 加随机抖动，别一批 key 同时过期；启动时还会预热店铺类型、热店这些。

**深挖追问链**：
1. 逻辑过期和物理过期区别？ → **答**：Redis 里 key 可以不过期，数据里带个逻辑时间，到了就后台线程重建，前台先返回旧的，不会一下子全打到 DB。
2. 空值缓存 TTL？ → **答**：设短一点，别占太多内存；Bloom 误判了还是会查 DB，查不到就缓存空值。

**本项目实现**：`hmdp-common/.../CacheClient`（queryWithLogicalExpire、randomTtl）  
**可主动提的 trade-off**：逻辑过期有短暂不一致窗口。

---

### Q2.2 Bloom Filter 三域分别保护什么？

**面试官意图**：Bloom 业务落地。

**口述参考（约 30 秒）**：Bloom 我分了三个域：店铺 `shop:bloom`、笔记 `blog:bloom`、优惠券 `voucher:bloom`。读之前先 `mightContain`，如果返回 false，那 ID 一定不存在，直接拒绝，不用再查 DB。

**深挖追问链**：
1. 误判怎么办？ → **答**：Bloom 说「可能存在」还是会查 DB；说「不存在」那是 100% 不存在。
2. 删店铺后 Bloom 还有 id？ → **答**：标准 Bloom 删不了单个元素，所以靠 DB 查不到加空值缓存，再加上定时 rebuild 从数据库全量同步。

**本项目实现**：`BloomFilterManager`、`BloomFilterDomain`（shop/social/voucher 各服务）  
**可主动提的 trade-off**：详见 [BLOOM_FILTER_GUIDE.md](./BLOOM_FILTER_GUIDE.md)。

---

### Q2.3 Bloom 什么时候 rebuild？

**面试官意图**：运维闭环。

**口述参考（约 30 秒）**：几个时机：服务启动时 `CacheWarmupRunner` 会全量 rebuild；新增店铺、笔记、券的时候会 `add` 进去；另外有个定时任务，比如凌晨 3 点 rebuild；管理员也可以手动调 `/admin/bloom/rebuild/{domain}`。

**深挖追问链**：
1. rebuild 数据来源？ → **答**：从 MySQL 把 id 扫出来，重新建 Bloom。
2. 监控指标？ → **答**：有 reject、false_positive、rebuild 次数这些，可以接 Prometheus。

**本项目实现**：`BloomFilterRebuildScheduler`、`BloomFilterAdminController`（shop 服务）  
**可主动提的 trade-off**：rebuild 期间 CPU/Redis 压力，可低峰执行。

---

### Q2.4 店铺详情读路径口述

**面试官意图**：穿透方案串联。

**口述参考（约 30 秒）**：用户查 `GET /shop/{id}`，先过 Bloom，再过 CacheClient 查缓存，miss 了才查 DB，然后写回缓存，不存在也会缓存空值。顺便访问时用 HyperLogLog 记一下 UV。

**深挖追问链**：
1. 热点店用哪种缓存？ → **答**：热门店走逻辑过期那条路，key 类似 `cache:shop:hot:{id}`，防击穿。
2. 类型列表呢？ → **答**：`cache:shop:type:list`，启动预热时就写进去了。

**本项目实现**：`ShopServiceImpl.queryById`、`ShopTypeServiceImpl`  
**可主动提的 trade-off**：热点识别可自动化，当前偏配置+预热。

---

### Q2.5 GEO 附近店铺怎么实现？

**面试官意图**：Redis GEO 命令。

**口述参考（约 30 秒）**：按店铺类型建 Redis GEO，key 是 `shop:geo:{typeId}`。前端地图页调 `GET /shop/of/type`，带上坐标，后端用 GEORADIUS 查附近的店，类型列表本身也有缓存。

**深挖追问链**：
1. 坐标哪来的？ → **答**：店铺表里有 x、y，预热或者更新店铺时写到 Redis GEO 里。
2. 和 MySQL 算距离比？ → **答**：列表页高频查询，放 Redis 内存里算更合适。

**本项目实现**：`ShopServiceImpl.queryShopByType`、前端 `map.html`  
**可主动提的 trade-off**：精度与范围需调 radius 参数。

---

### Q2.6 CacheClient 为什么在 common 模块？

**面试官意图**：公共能力抽取。

**口述参考（约 30 秒）**：穿透、击穿、雪崩那套逻辑好几个服务都要用，我就抽到 `hmdp-common` 的 `CacheClient` 里了。Gateway 是 Reactive 的，不会加载它，所以加了 `@ConditionalOnWebApplication(SERVLET)`。

**深挖追问链**：
1. 各服务 Redis 连接？ → **答**：每个服务自己的 RedisTemplate、Redisson，key 前缀在 `RedisConstants` 里约定好。
2. 分布式锁也在 common？ → **答**：对，lock 包也在 common，RedLock 三节点配置一起的。

**本项目实现**：`hmdp-common/.../CacheClient`、`HmdpLockAutoConfiguration`  
**可主动提的 trade-off**：过度共享 jar 会耦合，本项目 api/common 边界清晰。

---

### Q2.7 缓存和 DB 不一致怎么处理？

**面试官意图**：更新策略。

**口述参考（约 30 秒）**：常规读写是 Cache Aside：先更新 DB，再删缓存。店铺 update 会删 `cache:shop:{id}`。Bloom 新增实体时 add 一下；删实体 Bloom 删不掉，靠 rebuild。秒杀库存不一样，以 Redis 为准，Lua 扣，异步写 DB。

**深挖追问链**：
1. 先删缓存还是先写 DB？ → **答**：一般先写 DB 再删缓存；并发特别狠的话可以延时双删。
2. 秒杀库存能走这套吗？ → **答**：不行，秒杀必须 Redis Lua 原子扣，DB 是后面 MQ 异步跟上的。

**本项目实现**：`ShopServiceImpl.update`、秒杀 Lua 分离  
**可主动提的 trade-off**：强一致需 Canal/订阅，本项目未上。

---

### Q2.8 为什么缓存四件套和 Bloom 一起写进简历？

**面试官意图**：是否堆砌名词。

**口述参考（约 30 秒）**：简历里写一起，是因为穿透其实有两层：Bloom 先把瞎编的 id 挡在外面；合法格式但不存在的 id，靠空值缓存。击穿、雪崩、预热是另外三个问题。面试里我会拆开讲，显得不是堆名词。

**深挖追问链**：
1. 只有 Bloom 够吗？ → **答**：不够，新 id Bloom 会通过，还得有空值缓存。
2. 只有空值够吗？ → **答**：也不够，恶意随机 id 会把 DB 打穿，Bloom 得在前面挡一道。

**本项目实现**：冒烟脚本 `GET /shop/99999` 期望失败（Bloom）  
**可主动提的 trade-off**：简历一条合并写，面试拆开讲层次。

**本章自检**：能否说清穿透两层防御？能否说出三个 Bloom key 前缀？

---

## 第 3 章：秒杀 Lua + Sentinel + RocketMQ + 订单（9 题）

### Q3.1 秒杀同步链路口述（从点击到返回 orderId）

**面试官意图**：核心链路。

**口述参考（约 30 秒）**：用户点秒杀，先进来限流，Bloom 验券 id，然后 Lua 脚本原子扣 Redis 库存、把用户写进 set 去重，生成 orderId，发一条 RocketMQ 消息，马上把 orderId 返回给前端。后面消费者异步落库，再发通知 MQ。

**深挖追问链**：
1. 为什么同步路径要短？ → **答**：入口只做 Redis 原子操作，MySQL 慢也不堵秒杀接口，起到削峰作用。
2. 前端怎么知道成功？ → **答**：拿着 orderId 轮询订单接口，或者看通知未读数有没有涨。

**本项目实现**：`VoucherOrderServiceImpl.seckillVoucher`、`seckill-mq.lua`  
**可主动提的 trade-off**：轮询可改 WebSocket/SSE。

---

### Q3.2 为什么必须用 Lua？

**面试官意图**：原子性。

**口述参考（约 30 秒）**：扣库存和「一个用户只能下一单」必须原子，拆成多条 Redis 命令会有并发问题，可能超卖或者重复下单。Lua 在 Redis 里单线程执行，整个脚本是一原子操作。

**深挖追问链**：
1. Lua 返回值含义？ → **答**：0 成功，1 库存不够，2 重复下单，业务里按这个分支处理。
2. 能用 WATCH/MULTI 吗？ → **答**：可以，但 Lua 更短、往返次数少，代码也好读。

**本项目实现**：`seckill-mq.lua` 全文约 16 行  
**可主动提的 trade-off**：脚本变更需兼容滚动发布。

---

### Q3.3 Lua 成功但 MQ 发送失败怎么办？

**面试官意图**：部分失败。

**口述参考（约 30 秒）**：这是我最会主动说的一个边界：Lua 已经扣了库存、用户也进 set 了，如果 MQ 发送失败，DB 里就没有订单。本地我用 `Reset-SeckillRedis` 脚本把 stock 和 set 清掉；生产应该上 Outbox 或者事务消息。

**深挖追问链**：
1. 怎么发现这种不一致？ → **答**：对账，比 Redis 里下单 set 和 DB 订单；冒烟也会看 MQ 发送是否成功。
2. 改进方案？ → **答**：本地消息表定时重发，或者 RocketMQ 事务消息。

**本项目实现**：`scripts/http-smoke-micro.ps1` 中 `Reset-SeckillRedis`  
**可主动提的 trade-off**：诚实说明本地开发环境用脚本兜底，生产应改成 Outbox 或事务消息。

---

### Q3.4 RocketMQ 在本项目的 Topic 与消费流程？

**面试官意图**：MQ 架构。

**口述参考（约 30 秒）**：两个 Topic：`hmdp-order-created` 是 voucher 发、voucher 消费，负责落库；落库成功后再发 `hmdp-notify-event`，social 消费写通知表。

**深挖追问链**：
1. 为什么生产和消费都在 voucher？ → **答**：订单逻辑就在券域，落库代码也在 voucher；再大一点的系统可以拆独立 order 服务。
2. 消息体格式？ → **答**：JSON，DTO 在 `hmdp-api` 里，`OrderCreatedEvent`、`NotifyEvent`。

**本项目实现**：`MqTopics`、`OrderMqProducer`、`OrderCreatedConsumer`、`NotifyMqProducer`  
**可主动提的 trade-off**：需配 brokerIP1 本地可连。

---

### Q3.5 消费者如何保证幂等？

**面试官意图**：重复消费。

**口述参考（约 30 秒）**：orderId 全局唯一；消费时用 RedLock 锁 orderId，走 `processOrderWithLock`；DB 上还有 user 加 voucher 的唯一索引，插过了就直接跳过。

**深挖追问链**：
1. MQ 至少一次会怎样？ → **答**：同一条消息消费两次，第二次 insert 失败或者查重发现已经有了，就不会重复落库。
2. 锁粒度？ → **答**：按 orderId 或者 user+voucher，用 `DistributedLockTemplate` 包一层。

**本项目实现**：`OrderCreatedConsumer`、`VoucherOrderServiceImpl.processOrderWithLock`  
**可主动提的 trade-off**：RedLock 有争议，生产可换 Redisson RLock 单节点或 DB 乐观锁。

---

### Q3.6 Sentinel 和 Gateway 限流怎么分工？

**面试官意图**：多层限流。

**口述参考（约 30 秒）**：两层：Gateway 对路由做 QPS 限流，先把总流量挡住；秒杀方法上还有 `@SentinelResource("seckillVoucher")` 做资源级限流；代码里还有 `RateLimitHelper` 做用户级、全局限流。

**深挖追问链**：
1. 限流触发返回什么？ → **答**：BlockException 统一处理，给用户「太火爆了」这类提示。
2. Dashboard？ → **答**：Sentinel 8858 端口可以看规则和实时 QPS。

**本项目实现**：`SeckillSentinelConfig`、`GatewaySentinelConfig`  
**可主动提的 trade-off**：规则持久化到 Nacos 更适合多环境。

---

### Q3.7 券订单状态机？

**面试官意图**：业务闭环。

**口述参考（约 30 秒）**：订单有四个状态：1 待支付，秒杀异步落库后一般是这个；2 已支付，用户调 pay；3 已核销，商户 verify；4 已取消，超时或者主动取消。普通领券可能直接就是已支付。

**深挖追问链**：
1. 15 分钟超时谁做？ → **答**：`OrderExpireScheduler` 定时扫 status=1 且超时的，改成 4，并把 Redis 秒杀库存加回去。
2. 商户核销接口？ → **答**：`POST /voucher-order/verify`，要 MERCHANT 角色，还要校验券是不是你店的。

**本项目实现**：`OrderExpireScheduler`、`VoucherOrderServiceImpl.payOrder/verifyOrder`  
**可主动提的 trade-off**：定时扫描非精确到秒，可用延迟 MQ。

---

### Q3.8 为什么不用 Seata 做秒杀一致性？

**面试官意图**：分布式事务选型。

**口述参考（约 30 秒）**：秒杀场景我刻意没用 Seata。我要的是快：Lua 保证不超卖，MQ 保证最终落库，接受短暂不一致。2PC 那种会把 RT 拖很长，Seata 运维成本也高，ROI 不划算。

**深挖追问链**：
1. 什么场景才要 Seata？ → **答**：跨库转账这种必须同时成功或失败的，才值得上分布式事务。
2. 失败补偿？ → **答**：超时释库存、MQ 重试、人工对账，这几条兜住就行。

**本项目实现**：[MICROSERVICES_SECKILL.md](./MICROSERVICES_SECKILL.md)  
**可主动提的 trade-off**：简历写「刻意不用 Seata」显思考深度。

---

### Q3.9 分层限流具体怎么做的？

**面试官意图**：RateLimit 细节。

**口述参考（约 30 秒）**：验证码、秒杀都有全局限流加用户级限流，比如用户 1 秒 1 次那种；再配合 Sentinel 和方法级资源；非法券 id 还会被 Bloom 挡掉。

**深挖追问链**：
1. 限流 key 设计？ → **答**：类似 `rate:seckill:global`、`rate:seckill:user:{userId}`，Redis 计数或滑动窗口。
2. 被限流用户体验？ → **答**：返回业务 fail，前端提示稍后再试。

**本项目实现**：`RateLimitHelper`、`VoucherOrderServiceImpl.seckillVoucher` 入口  
**可主动提的 trade-off**：精确滑动窗口用 Redis Lua 更准。

**本章自检**：能否画 Lua→MQ→Consumer→Notify 时序？能否说 Lua 三个返回值？

---

## 第 4 章：社交 Feed + MQ 通知（6 题）

### Q4.1 Feed 推模式怎么实现的？

**面试官意图**：社交读模型。

**口述参考（约 30 秒）**：我用的是推模式：用户发帖之后，把 blogId 写到每个粉丝的 Feed 里，Redis 用 ZSet，key 像 `feed:user:{fanId}`，score 是时间戳。拉 Feed 就 ZREVRANGE 按时间倒序分页。

**深挖追问链**：
1. 推模式缺点？ → **答**：大 V 粉丝特别多会有写放大，以后可以改拉模式或者推拉结合。
2. 删帖怎么办？ → **答**：删 DB 的同时，把 Feed ZSet 和点赞 ZSet 里相关数据清掉。

**本项目实现**：`BlogServiceImpl.saveBlog`、`queryBlogOfFollow`  
**可主动提的 trade-off**：本项目粉丝量教学规模，推模式够用。

---

### Q4.2 点赞和关注数据结构？

**面试官意图**：Redis 结构选型。

**口述参考（约 30 秒）**：点赞用 ZSet，key 像 `blog:liked:{blogId}`，member 是 userId，score 是时间，方便按时间排。关注用 Set，key 像 `follows:{userId}`。互关可以双向 Set 或者查两次。

**深挖追问链**：
1. 为什么点赞用 ZSet？ → **答**：不光要知谁点了，有时候还要按点赞时间排序展示。
2. 热点 key？ → **答**：超级大 V 的笔记 ZSet 会很大，可以分片或者只保留最近 N 条加热度计数。

**本项目实现**：`BlogServiceImpl.likeBlog`、`FollowServiceImpl`  
**可主动提的 trade-off**：超大规模应用 Redis + DB 双写异步。

---

### Q4.3 二级评论怎么做的？

**面试官意图**：parentId 模型。

**口述参考（约 30 秒）**：评论表有个 `parent_id`：一级评论 parent 是 0 或 null；回复某条评论就把 parentId 设成那条评论的 id。前端按这个字段嵌套渲染就行。

**深挖追问链**：
1. 查评论列表 SQL？ → **答**：按 blogId 查出来，在内存里组树；量特别大可以只展示两级。
2. 通知被回复用户？ → **答**：可以扩展 notify 类型 COMMENT，我项目里重点做的是秒杀成功通知。

**本项目实现**：`BlogCommentsServiceImpl`、前端嵌套展示  
**可主动提的 trade-off**：深层嵌套 UI 需限制层级。

---

### Q4.4 秒杀成功通知怎么跨服务？

**面试官意图**：MQ 驱动协作。

**口述参考（约 30 秒）**：voucher 落库之后会 `NotifyMqProducer` 发 `hmdp-notify-event`；social 的 `NotifyEventConsumer` 消费，写 `tb_notify` 表；用户调 `GET /notify/unread` 看未读数。

**深挖追问链**：
1. 为什么不在 voucher 直接写 notify 表？ → **答**：通知表在 social 库，跨库用 MQ 事件解耦，各管各的域。
2. 消费失败？ → **答**：RocketMQ 会重试；幂等可以按 eventId 或业务键去重。

**本项目实现**：`NotifyEvent`、`NotifyEventConsumer`、`NotifyServiceImpl`  
**可主动提的 trade-off**：最终一致，用户可能短暂看不到通知。

---

### Q4.5 笔记 Bloom 和店铺 Bloom 区别？

**面试官意图**：多域 Bloom。

**口述参考（约 30 秒）**：同一套 `BloomFilterManager`，按域分 SHOP、BLOG、VOUCHER。笔记读路径比如 `queryBlogById`、收藏前都会先过 Bloom。

**深挖追问链**：
1. social 和 shop 各有一份 Manager？ → **答**：各服务 jar 里都有自己的 bloom 包，连各自用的 Redis。
2. 收藏笔记为何要 Bloom？ → **答**：防止对不存在的 blogId 做写操作，白打 DB。

**本项目实现**：`hmdp-social-service/.../BloomFilterManager`  
**可主动提的 trade-off**：多实例 rebuild 需协调只跑一次或分域。

---

### Q4.6 UGC 笔记 CRUD 和权限？

**面试官意图**：业务完整性。

**口述参考（约 30 秒）**：登录用户能发、改、删自己的笔记；`GET /blog/hot` 这种热点列表可以公开看。删帖时会顺带清 Feed 和点赞相关的 Redis。

**深挖追问链**：
1. 编辑权限？ → **答**：只有作者 userId 对得上才能 PUT。
2. 商户角色能发帖吗？ → **答**：MERCHANT 本身也有 USER 能力，可以发帖，另外还能走商户发券那些接口。

**本项目实现**：`BlogController`、`BlogServiceImpl.deleteBlog`  
**可主动提的 trade-off**：内容审核未做，可提敏感词过滤扩展。

**本章自检**：能否画 Notify MQ 跨 voucher→social？能否说 Feed 的 Redis 类型？

---

## 第 5 章：签到 BitMap + HyperLogLog + 商户闭环（5 题）

### Q5.1 签到 BitMap 怎么实现？连续奖励呢？

**面试官意图**：Redis BitMap 应用。

**口述参考（约 30 秒）**：签到用 Redis BitMap，key 类似 `sign:{userId}:{yyyyMM}`，用 dayOfMonth 当 offset，GETBIT/SETBIT 判断今天签没签。连续天数可以扫 BitMap 算，或者维护 counter；连续 7 天送积分在 `UserServiceImpl.sign` 里。

**深挖追问链**：
1. 为什么用 BitMap 不用 String？ → **答**：一个月最多 31 天，31 个 bit 就够了，特别省内存。
2. 跨月连续怎么算？ → **答**：看上月最后几天加本月开头，拼一下连续逻辑。

**本项目实现**：`UserServiceImpl.sign`、`SignStatusVO`  
**可主动提的 trade-off**：时区需统一 server 时间。

---

### Q5.2 HyperLogLog UV 统计原理和使用？

**面试官意图**：近似计数。

**口述参考（约 30 秒）**：店铺、笔记被访问时，用 HyperLogLog 记 UV，比如 `PFADD shop:uv:{id}`。访客标识登录用户用 `u:{userId}`，匿名用 `ip:{addr}`，返回时用 `PFCOUNT` 给个近似 UV，内存占用很小。

**深挖追问链**：
1. 误差多大？ → **答**：标准 HLL 大概 0.81% 误差，亿级去重也就 KB 级别内存。
2. 能查「谁看过」吗？ → **答**：不行，只要个数不要明细，HLL 就合适。

**本项目实现**：`ShopServiceImpl`、`BlogServiceImpl` 内 UV 逻辑、`UvHelper`  
**可主动提的 trade-off**：要明细需 Set 或日志离线统计。

---

### Q5.3 商户发券流程和权限？

**面试官意图**：MERCHANT 闭环。

**口述参考（约 30 秒）**：商户 MERCHANT 登录后，管自己的店铺，调 `POST /voucher` 发券，可以发普通券也可以发秒杀券，券会关联 shopId。接口上有 `@RequireRole(MERCHANT)`，还会校验店铺是不是你的。

**深挖追问链**：
1. ADMIN 呢？ → **答**：ADMIN 所有写接口都能动。
2. 秒杀券库存放哪？ → **答**：DB 里 `tb_seckill_voucher.stock`，Redis 里 `seckill:stock:{voucherId}`，启动或预热时要对齐。

**本项目实现**：`VoucherController`、`VoucherServiceImpl.save`  
**可主动提的 trade-off**：库存双写需预热/对账一致。

---

### Q5.4 商户核销订单怎么做？

**面试官意图**：O2O 闭环。

**口述参考（约 30 秒）**：商户调 `POST /voucher-order/verify`，body 里带 orderId。服务端看订单是不是 status=2 已支付，券是不是属于你店的，没问题就改成 status=3 已核销。

**深挖追问链**：
1. 用户自己能核销吗？ → **答**：用户走 `POST /use` 那条路，角色是 USER，逻辑类似。
2. 重复核销？ → **答**：状态机卡着，不是已支付就拒绝。

**本项目实现**：`VoucherOrderServiceImpl.verifyOrder`  
**可主动提的 trade-off**：线下扫码核销可扩展二维码+幂等 token。

---

### Q5.5 积分奖励和签到怎么挂钩？

**面试官意图**：用户激励。

**口述参考（约 30 秒）**：签到成功会更新连续天数，达到阈值比如 7 天，就给 `tb_user_info` 加积分。规则现在写在代码常量里，也可以挪到配置中心。

**深挖追问链**：
1. 积分用途？ → **答**：当前用于用户激励展示，后续可以扩展成兑券、等级权益或商户活动门槛。
2. 并发奖励？ → **答**：签到本身写 Redis BitMap，连续 7 天发积分时用 RedLock 加奖励键 `SETNX`，避免同一个月重复发放。

**本项目实现**：`UserServiceImpl.sign`、user 域库  
**可主动提的 trade-off**：高并发签到可 Redis 原子 + 异步写 DB。

**本章自检**：能否解释 BitMap offset？能否说 HLL 适用场景？

---

## 第 6 章：RedLock + BFF + 工程化（7 题）

### Q6.1 RedLock 为什么用三个 Redis 节点？

**面试官意图**：分布式锁架构。

**口述参考（约 30 秒）**：RedLock 要多数派加锁成功，本地我用三个 Redis 容器 16379 到 16381 模拟。代码里是 `RedLockClientFactory` 创建客户端，业务通过 `DistributedLockTemplate` 统一加锁解锁。

**深挖追问链**：
1. 和单节点 Redisson 锁区别？ → **答**：单节点挂了可能锁丢了；RedLock 容错好一点，不过学术界也有争议，面试里我会说我知道争议。
2. 哪些场景用 RedLock？ → **答**：本项目主要用于连续 7 天签到发积分这种奖励幂等路径；秒杀订单消费走消费锁、MultiLock 和 DB 幂等校验，不硬套 RedLock。

**本项目实现**：`hmdp-common/lock/`、[DISTRIBUTED_LOCK_GUIDE.md](./DISTRIBUTED_LOCK_GUIDE.md)  
**可主动提的 trade-off**：Martin vs Antirez 争论，面试可说「了解争议，生产按公司规范选型」。

---

### Q6.2 八种锁类型怎么选？

**面试官意图**：锁模板设计。

**口述参考（约 30 秒）**：我在 common 里封装了多种锁类型，REENTRANT、FAIR、READ、WRITE、RED_LOCK 这些，用 `@DistributedLock` 注解加 AOP 或 `DistributedLockTemplate` 按场景选。比如连续签到奖励用 RED_LOCK，秒杀消费用 REENTRANT/MultiLock，Bloom rebuild 用 FAIR。

**深挖追问链**：
1. 读锁写锁场景？ → **答**：缓存 rebuild 多读少写，可以用 READ/WRITE，看具体实现。
2. 锁超时？ → **答**：`LockProperties` 里配 leaseTime、waitTime，防止死锁。

**本项目实现**：`DistributedLockAspect`、`LockType`  
**可主动提的 trade-off**：过度封装增加学习成本，但统一监控 `LockMetrics`。

---

### Q6.3 search BFF 聚合流程与失败降级？

**面试官意图**：BFF 模式。

**口述参考（约 30 秒）**：用户搜 `GET /search?q=`，打到 search-service，它自己不连库，通过 OpenFeign 调 shop 的 `searchByName` 和 social 的 `searchByKeyword`，再拼成 `SearchResultVO` 返回。现在这两个下游查询已经从串行改成 CompletableFuture 并行聚合，并接了 Micrometer/Prometheus 统计耗时、失败和降级次数。

**深挖追问链**：
1. 为什么不在 Gateway 聚合？ → **答**：Gateway 应该保持「路由、鉴权、限流」这种基础设施职责，业务编排放 BFF。
2. 优化效果？ → **答**：本机 JMeter A/B 压测，100 线程、120 秒、240 QPS 目标吞吐下，P95 从 27ms 降到 19ms，P99 从 310ms 降到 198ms；这是同吞吐压力下延迟下降，不是生产极限 QPS。

**本项目实现**：`SearchServiceImpl`、无 DB 配置  
**可主动提的 trade-off**：关键词 LIKE 全表扫，必须上 ES。

---

### Q6.4 Feign Fallback 怎么实现的？

**面试官意图**：熔断降级。

**口述参考（约 30 秒）**：Feign 接口在 `hmdp-api` 里，每个 client 配了 `FallbackFactory`，下游异常就记录日志，返回 `Result.fail` 或者空 data，配合 Sentinel 做限流熔断。

**深挖追问链**：
1. 和 Hystrix 关系？ → **答**：Spring Cloud 新版本一般用 Sentinel 或 Resilience4j，我这个项目用的是 Sentinel。
2. 降级后用户体验？ → **答**：比如搜索页可能只有店铺 tab 有结果，笔记 tab 空了，但页面还能开。

**本项目实现**：`ShopFeignFallbackFactory` 等  
**可主动提的 trade-off**：需区分「无结果」和「下游挂了」。

---

### Q6.5 冒烟脚本覆盖哪些场景？

**面试官意图**：工程化验收。

**口述参考（约 30 秒）**：`http-smoke-micro.ps1` 大概 22 项断言：Gateway 健康、Bloom 挡假店铺 id、搜索、密码登录、RBAC、商户发券、秒杀、等 MQ、查订单、notify 未读加一等等，相当于一条业务链路自动化验收。

**深挖追问链**：
1. 为什么用 curl 不用 Invoke-RestMethod？ → **答**：Gateway 是 Netty，PowerShell 原生 REST 我遇到过 hang，所以封装了 `gateway-http.ps1` 用 curl.exe。
2. MQ 等待？ → **答**：脚本有 `-MqWaitSec` 参数，异步落库完了再断言。

**本项目实现**：`scripts/http-smoke-micro.ps1`、`scripts/lib/gateway-http.ps1`  
**可主动提的 trade-off**：冒烟非压测，不含万级并发。

---

### Q6.6 JUnit 集成测试怎么跑？

**面试官意图**：自动化门禁。

**口述参考（约 30 秒）**：设环境变量 `MICRO_IT=true`，跑 `mvn test -pl hmdp-user-service -Dtest=MicroservicesIntegrationTest`。前提是 Gateway 和全套服务已经起来，它打的是真实 HTTP，不是 MockMvc。

**深挖追问链**：
1. 和 MockMvc 区别？ → **答**：MockMvc 测的是单个服务内部；集成测走 Gateway 9000，更接近真实联调。
2. CI 怎么接？ → **答**：`verify-micro-full.ps1` 把 Docker、编译、启服务、冒烟串在一起。

**本项目实现**：`MicroservicesIntegrationTest`、`verify-micro-full.ps1`  
**可主动提的 trade-off**：集成测慢，适合 PR 门禁非每次 commit。

---

### Q6.7 TraceId + Actuator 如何支撑排障？

**面试官意图**：可观测性。

**口述参考（约 30 秒）**：Gateway 有 `TraceIdGlobalFilter` 生成或透传 `X-Trace-Id`，业务服务 `TraceIdFilter` 打进 MDC，日志能串起来。健康检查看 `/actuator/health`；Prometheus 还有 seckill、bloom、lock 这些自定义指标。

**深挖追问链**：
1. 跨 MQ  trace？ → **答**：现在还没做，可以把 traceId 塞进 Message Header，这是我能说的改进点。
2. Knife4j？ → **答**：每个服务 8081 到 8085 各自有 `/doc.html`，Gateway 没做聚合。

**本项目实现**：`TraceIdFilter`、`MetricsConfig`、各服务 Actuator  
**可主动提的 trade-off**：完整链路需 SkyWalking agent。

**本章自检**：能否说出冒烟里秒杀断言步骤？能否说 RedLock 三个端口？

---

## 附录：简历 bullet → 章节索引

| 简历亮点 | 对应章节 |
|----------|----------|
| 双 Token + RBAC | 第 1 章 |
| 缓存四件套 + Bloom + GEO | 第 2 章 |
| 秒杀 Lua + Sentinel + MQ + 订单 | 第 3 章 |
| Feed/评论/MQ 通知 | 第 4 章 |
| 签到 BitMap + HLL + 商户核销 | 第 5 章 |
| RedLock + search BFF + 测试 | 第 6 章 |
| 架构总览 | 第 0 章 |

## 模拟拷打路线（45–60 分钟）

1. **开场** Q0.1 → Q0.2（5 min）
2. **挑一条亮点深挖** 如秒杀 Q3.1→Q3.2→Q3.3→Q3.5（15 min）
3. **交叉** 鉴权 Q1.2 + 缓存 Q2.1 + 分库 Q0.4（10 min）
4. **工程** Q6.5 + Q6.1（5 min）
5. **开放** 「如果 QPS 10 万怎么改？」→ 我会说：Gateway 和业务服务水平扩容、Redis 集群、MQ 分区、MySQL 读写分离、搜索上 ES，入口 CDN，这些按层讲（5 min）

---

**总题数**：49 题（第 0–6 章），覆盖版本 A 全部技术点。**口述参考** 可按面试语气直接练；每章自检过了再 mock 一轮连续追问。
