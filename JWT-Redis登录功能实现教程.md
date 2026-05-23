# JWT + Redis 登录功能实现教程（老师带做版）

> 你好！这份教程会用**老师带做**的方式，带你从零实现黑马点评的 JWT + Redis 混合登录。
>
> 我会尽量讲清楚三件事：**为什么要这么做、背后的逻辑是什么、每行代码在干什么**。
>
> 如果你已经写完了代码，想查「请求进来后怎么流转」，请看：[JWT-Redis混合认证执行流程.md](./JWT-Redis混合认证执行流程.md)

---

## 写在前面：你要实现的是什么？

想象一个场景：

1. 用户输入手机号 + 验证码，点「登录」
2. 后端说：「好，给你一张**通行证**（Token）」
3. 之后用户每次访问「个人中心」「发笔记」，都要带上这张通行证
4. 后端看到通行证，就知道「哦，这是张三」
5. 用户点「登出」，通行证立刻作废

我们要做的，就是这套**登录 → 持票访问 → 登出**的完整逻辑。

---

## 第 1 课：改造前，项目是怎么做的？

### 1.1 原来的方案（UUID + Redis）

改造之前，项目已经有一套能用的登录，但比较简单：

```
用户登录成功
  ↓
后端生成一个随机 UUID（比如 a1b2c3d4...）
  ↓
把这个 UUID 当钥匙，在 Redis 里存用户信息
  ↓
把 UUID 返回给前端
  ↓
前端以后每次请求，Header 里带上这个 UUID
  ↓
后端用这个 UUID 去 Redis 查用户是谁
```

**打个比方：** UUID 就像一张**没有防伪标记的临时门禁卡**。卡号对了就能进，但别人伪造一张同样格式的卡，系统分不出来。

原来的核心代码长这样：

```java
// UserServiceImpl.login() 改造前的末尾

// 1. 生成随机字符串，当作 token
String token = UUID.randomUUID().toString(true);

// 2. 拼接 Redis 的 Key：login:token:随机uuid
String tokenKey = LOGIN_USER_KEY + token;

// 3. 把用户信息（id、昵称、头像）存进 Redis
stringRedisTemplate.opsForHash().putAll(tokenKey, userMap);

// 4. 设置 30 分钟（原来其实是 36000 分钟）后过期
stringRedisTemplate.expire(tokenKey, LOGIN_USER_TTL, TimeUnit.MINUTES);

// 5. 把这个 UUID 直接返回给前端
return Result.ok(token);
```

拦截器那边更简单——**Header 里是什么，就直接拿去查 Redis**：

```java
// RefreshTokenInterceptor 改造前

// 从前端请求头取出 token（其实就是 UUID）
String token = request.getHeader("authorization");

// 直接拼 Key 查 Redis，没有任何「验真伪」的步骤
String key = LOGIN_USER_KEY + token;
Map<Object, Object> userMap = stringRedisTemplate.opsForHash().entries(key);
```

### 1.2 为什么要改？

| 问题 | 通俗解释 |
|------|----------|
| README 写了 JWT，代码却没有 | 文档和实现不一致，面试不好讲 |
| UUID 无法验签 | 像没有防伪标记的门禁卡，不安全 |
| 登出没实现 | 用户点退出，后端啥也没做 |
| 会话 TTL 太长 | 36000 分钟 ≈ 25 天，不好解释 |

### 1.3 我们的改造目标

记住这四句话就够了：

1. **登录时**：不再返回裸 UUID，而是返回 **JWT**（带签名的通行证）
2. **Redis 里**：仍然存用户信息，但 Key 的后缀改成 JWT 里的 **jti**
3. **每次请求**：先验 JWT 真假，再用 jti 查 Redis
4. **登出时**：删掉 Redis 里的会话，通行证立刻失效

**好消息：前端一行都不用改！** 仍然用 `authorization` 请求头传 Token。

---

## 第 2 课：动手之前，先把思路想清楚

### 2.1 为什么不直接用「纯 JWT」？

这是很多同学会问的第一个问题。

**纯 JWT** 的意思是：登录后发一张票，票里写着用户是谁，以后只验票，**不查 Redis**。

问题在于：**登出很难做**。票发出去之后，在过期之前始终有效。用户点了「退出」，后端没有地方记录「这张票作废了」。

**纯 Redis + UUID** 的问题是：登出好做，但 **UUID 没有签名**，谁都能编一个。

所以我们选 **JWT + Redis 混合**：

| 组件 | 干什么 | 打个比方 |
|------|--------|----------|
| **JWT** | 证明「这张票是本系统发的、没被改过」 | 票上的防伪水印 |
| **Redis** | 存用户详情、支持续期、支持登出删除 | 后台的「在册访客名单」 |
| **jti** | 连接 JWT 和 Redis 的桥梁 | 票号，名单里按票号查人 |

### 2.2 一张图看懂整体思路

```mermaid
flowchart TB
    subgraph login [登录时]
        A[验证码通过] --> B[生成 jti]
        B --> C[用户信息写入 Redis]
        B --> D[用 jti 签发 JWT]
        D --> E[返回 JWT 给前端]
    end

    subgraph request [每次请求时]
        F[前端带 JWT] --> G[验签 JWT 取出 jti]
        G --> H[用 jti 查 Redis]
        H --> I[写入 UserHolder]
        I --> J[业务代码 getUser]
    end

    subgraph logout [登出时]
        K[解析 JWT 取 jti] --> L[删除 Redis 会话]
    end
```

### 2.3 四个关键设计决定（务必理解）

#### 决定 1：jti 是什么？为什么需要它？

**jti** = JWT ID，每次登录生成一个唯一的会话编号。

```
JWT 里面：  { jti: "abc123", userId: 1, exp: 过期时间 }
Redis 里面： login:token:abc123  →  { id, nickName, icon }
```

**为什么不直接把 Redis Key 写进 JWT 里随便一个字段？**  
因为 `jti` 是 JWT 标准字段，jjwt 库有 `setId()` / `getId()` 直接对应，用起来规范。

**为什么前端拿的是 JWT，不是 jti？**  
因为 JWT 带签名，jti 只是其中一段数据。前端不需要知道 jti 是什么，整个 JWT 字符串当黑盒传给后端就行。

#### 决定 2：JWT 里为什么只放 userId，不放昵称？

```java
// JWT 里放这些就够了
.setId(jti)
.claim("userId", userId)

// 昵称、头像放 Redis，不放 JWT
```

**原因：** 用户改昵称后，JWT 里的旧昵称不会自动更新。如果昵称在 Redis 里，改完立刻生效，用户不用重新登录。

#### 决定 3：为什么保留两个拦截器，只改其中一个？

项目本来就有「双拦截器」设计，我们**不要推翻重来**，只改 Token 解析方式：

| 拦截器 | 执行顺序 | 干什么 | 改不改 |
|--------|----------|--------|--------|
| RefreshTokenInterceptor | 先（order=0） | 有 Token 就解析用户、续期 | **要改** |
| LoginInterceptor | 后（order=1） | 没用户就 401 | **不改** |

**为什么分两个？**  
RefreshTokenInterceptor 对**所有路径**生效（包括商铺浏览等公开页），有 Token 就帮你刷新会话；LoginInterceptor 只对**需要登录的路径**拦截。职责分开，代码更清晰。

#### 决定 4：JWT 过期时间和 Redis TTL 为什么设成一样（30 分钟）？

避免这种尴尬：

- JWT 没过期，但 Redis 已经删了 → 用户莫名其妙被踢下线
- Redis 还在，但 JWT 过期了 → 验签失败，同样 401

**统一 30 分钟**，逻辑好理解，调试也方便。

---

## 第 3 课：跟着做——6 步写代码

> **建议：** 严格按顺序来。每写完一步，编译一次。不要一次全改完再编译，出了问题很难查。

---

### Step 1：引入 JWT 库 + 写配置文件

#### 为什么要先做这一步？

后面所有 JWT 相关代码，都依赖 **jjwt 这个第三方库**。没有库，也没地方读密钥和过期时间，后面的类写不出来。

#### 做什么？

**文件 1：`pom.xml`** — 添加 Maven 依赖

```xml
<!-- 
  jjwt：Java 里用得最多的 JWT 工具库
  帮我们完成：签发 Token、验签、解析 Payload
  不用自己手写 Base64 和 HMAC 算法
-->
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt</artifactId>
    <version>0.9.1</version>
</dependency>
```

**文件 2：`application.yaml`** — 添加 JWT 配置

```yaml
jwt:
  # secret：签名密钥，相当于「盖章用的私章」
  # 只有知道这个密钥的服务端，才能签发和验证 JWT
  # 生产环境务必改成复杂随机字符串，不要泄露
  secret: hmdp-jwt-secret-key-change-in-prod

  # ttl-minutes：Token 有效期（分钟）
  # 30 表示登录后 30 分钟内有效
  ttl-minutes: 30
```

#### 这一步完成后

项目能编译，但**行为完全没变**——我们还没用到这些配置。

---

### Step 2：写配置读取类 + JWT 工具类

#### 为什么要先做工具类，而不是直接改登录？

这是编程里常用的思路：**先把「工具能力」封装好，再在各处调用**。

- 登录时要「签发 JWT」→ 调 `createToken()`
- 拦截器要「验 JWT、取 jti」→ 调 `getJti()`
- 登出时要「从 JWT 取 jti」→ 还是调 `getJti()`

集中写在一个 `JwtUtil` 里，避免三处各写一套解析逻辑，以后改密钥只改一处。

#### 文件 1：新建 `config/JwtProperties.java`

```java
@Data                                    // Lombok：自动生成 getter/setter
@Component                               // 注册为 Spring Bean，可被注入
@ConfigurationProperties(prefix = "jwt") // 自动读取 application.yaml 里 jwt 开头的配置
public class JwtProperties {

    private String secret;      // 对应 jwt.secret
    private long ttlMinutes;    // 对应 jwt.ttl-minutes
}
```

**这行代码在干什么？**  
Spring Boot 启动时，自动把 yaml 里的 `jwt.secret` 和 `jwt.ttl-minutes` 填进这个对象。以后任何类 `@Resource JwtProperties` 就能用。

#### 文件 2：新建 `utils/JwtUtil.java`

这是本教程**最核心的工具类**，我逐段讲解：

```java
@Slf4j
@Component
public class JwtUtil {

    // 通过构造器注入配置，拿到密钥和过期时间
    private final JwtProperties jwtProperties;

    public JwtUtil(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
    }
```

**--- 方法 1：createToken — 签发 JWT ---**

```java
    /**
     * 签发 JWT
     * @param jti    会话唯一 ID，会写入 JWT 的标准字段 jti
     * @param userId 用户 ID，作为自定义字段放入 Payload
     * @return 完整的 JWT 字符串，形如 eyJhbGci...xxx.yyy.zzz
     */
    public String createToken(String jti, Long userId) {
        return Jwts.builder()
                // setId：设置 JWT 标准字段 jti（JWT ID）
                // 后面拦截器通过 getId() 取回这个值，去 Redis 查用户
                .setId(jti)

                // claim：往 Payload 里塞自定义数据
                // 这里只塞 userId，不塞昵称——昵称在 Redis 里
                .claim("userId", userId)

                // signWith：用 HS256 算法 + 密钥签名
                // 签名保证 Token 不能被篡改（改一个字符验签就失败）
                .signWith(SignatureAlgorithm.HS256, jwtProperties.getSecret())

                // setExpiration：设置过期时间 = 当前时间 + 配置的分钟数
                .setExpiration(new Date(System.currentTimeMillis()
                        + jwtProperties.getTtlMinutes() * 60 * 1000))

                // compact：把 Header + Payload + Signature 拼成最终字符串
                .compact();
    }
```

**--- 方法 2：parseToken — 验签并解析 ---**

```java
    /**
     * 验签并解析 JWT
     * @return 解析成功返回 Claims（可以理解为 Payload 对象）；失败返回 null
     */
    public Claims parseToken(String token) {
        try {
            return Jwts.parser()
                    // 用同样的密钥验签——密钥不对，说明 Token 是伪造的
                    .setSigningKey(jwtProperties.getSecret())
                    // parseClaimsJws：验签 + 检查是否过期
                    // 任何一项不对都会抛异常
                    .parseClaimsJws(token)
                    // 取出 Payload 部分
                    .getBody();
        } catch (Exception e) {
            // 验签失败、Token 过期、格式错误，都会走到这里
            // 返回 null，表示「这个 Token 不可信」
            log.debug("JWT parse failed: {}", e.getMessage());
            return null;
        }
    }
```

**--- 方法 3：getJti — 最常用的快捷方法 ---**

```java
    /**
     * 从 JWT 中提取 jti
     * 拦截器和登出都会调用这个方法
     */
    public String getJti(String token) {
        Claims claims = parseToken(token);
        if (claims == null) {
            return null;  // Token 无效，没有 jti 可言
        }
        // getId() 对应签发时的 setId(jti)
        return claims.getId();
    }
}
```

#### 这一步完成后

运行单元测试验证（详见第 5 课）：

```powershell
$env:JAVA_HOME="J:\CBLFreeProject\12306\.tools\jdk-17"
cd J:\CBLFreeProject\hmdp\hm-dianping
mvn test -Dtest=JwtUtilTest
```

测试通过，说明「签发」和「验签」这两个基础能力已经 OK。

---

### Step 3：调整 Redis 会话过期时间

#### 为什么要改？

原来 `LOGIN_USER_TTL = 36000` 分钟（约 25 天），和 JWT 的 30 分钟严重不一致。

我们在 Step 1 里把 JWT 设成了 30 分钟，Redis 会话也应该 30 分钟，**两个时钟对齐**。

#### 做什么？

**文件：`utils/RedisConstants.java`**

```java
public class RedisConstants {
    // 验证码 Key 前缀，不变
    public static final String LOGIN_CODE_KEY = "login:code:";

    // 登录会话 Key 前缀，不变
    // 改造前 Key 长这样：login:token:{uuid}
    // 改造后 Key 长这样：login:token:{jti}
    // 前缀不变，只是后缀的含义从「裸 UUID」变成了「JWT 里的 jti」
    public static final String LOGIN_USER_KEY = "login:token:";

    // 改造前：36000L（太长）
    // 改造后：30L，单位是分钟，和 jwt.ttl-minutes 保持一致
    public static final Long LOGIN_USER_TTL = 30L;
}
```

#### 这一步完成后

编译通过即可，功能上还没有变化。

---

### Step 4：改造登录逻辑——JWT 在这里「出生」

#### 为什么要改这里？

登录是整个认证链路的**起点**。用户在这一步拿到 JWT，后面的拦截器、登出都依赖它。

#### 思路（先理解，再看代码）

改造前：UUID **就是** Token，直接返回。  
改造后：UUID 降级为 **jti**（会话编号），JWT 才是返回给前端的 Token。

```
改造前的流程：
  UUID ──→ 存 Redis ──→ 返回 UUID

改造后的流程：
  jti（UUID）──→ 存 Redis
       │
       └──→ 塞进 JWT ──→ 返回 JWT
```

#### 做什么？

**文件：`service/impl/UserServiceImpl.java`**

**第一处：注入 JwtUtil**

```java
@Resource
private StringRedisTemplate stringRedisTemplate;

@Resource
private JwtUtil jwtUtil;  // 新增：后面签发 JWT 要用
```

**第二处：改造 `login()` 方法末尾**

登录方法前半段（校验手机号、验证码、查用户/自动注册）**完全不动**，只改最后「存会话 + 返回 Token」的部分：

```java
    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        // ... 前面校验手机号、验证码、查用户的代码不变 ...

        // ===== 以下是从「存 Token」开始的改造部分 =====

        // 第 1 步：生成 jti（会话唯一 ID）
        // 这里仍然用 UUID 生成，但 UUID 不再直接返回给前端
        // 它只作为「这次登录的编号」，存在 JWT 和 Redis 里
        String jti = UUID.randomUUID().toString(true);

        // 第 2 步：把 User 对象转成 UserDTO，再转成 Map
        // 因为 Redis Hash 存的是 field-value 对，需要 Map 格式
        UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        // 所有值转成 String，避免 Redis 存类型混乱
                        .setFieldValueEditor((fieldName, fieldValue) -> fieldValue.toString()));

        // 第 3 步：拼接 Redis Key = "login:token:" + jti
        String tokenKey = LOGIN_USER_KEY + jti;

        // 第 4 步：用户信息写入 Redis Hash
        // 例如：HSET login:token:abc123 id 1 nickName user_xxx icon ...
        stringRedisTemplate.opsForHash().putAll(tokenKey, userMap);

        // 第 5 步：设置 30 分钟后过期
        stringRedisTemplate.expire(tokenKey, LOGIN_USER_TTL, TimeUnit.MINUTES);

        // 第 6 步：用 jti 和 userId 签发 JWT
        // 注意：返回给前端的是 token（JWT），不是 jti
        String token = jwtUtil.createToken(jti, user.getId());

        // 第 7 步：返回 JWT 给前端
        return Result.ok(token);
    }
```

#### 这一步完成后，怎么验证？

1. 调用登录接口，看返回的 `data` 是不是 `eyJ` 开头（JWT 格式）
2. 打开 Redis，看有没有 `login:token:xxx` 这样的 Key
3. **此时**带 JWT 访问 `/user/me` 还会 401——**这是正常的！** 因为拦截器还没改（Step 5 才改）

---

### Step 5：改造拦截器——JWT 在这里「被检查」

#### 为什么要改这里？

Step 4 之后，前端拿的是 JWT，但拦截器还在用「Header 值直接查 Redis」的老逻辑。

JWT 长这样：`eyJhbGciOiJIUzI1NiJ9.eyJqdGkiOi...`  
Redis Key 需要的是 jti：`abc123`  

**必须加一步：先从 JWT 里解析出 jti，再去查 Redis。**

#### 思路

```
改造前：
  Header 里的字符串 ──→ 直接当 Redis Key 后缀

改造后：
  Header 里的 JWT ──→ 验签 ──→ 取出 jti ──→ 用 jti 当 Redis Key 后缀
```

#### 做什么？

**文件 1：`utils/RefreshTokenInterceptor.java`**

整个 `preHandle` 方法逐行讲解：

```java
@Component  // 改成 Spring Bean，才能注入 JwtUtil
public class RefreshTokenInterceptor implements HandlerInterceptor {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private JwtUtil jwtUtil;  // 新增：用来验 JWT、取 jti

    @Override
    public boolean preHandle(HttpServletRequest request,
                             HttpServletResponse response,
                             Object handler) {

        // ① 从请求头取 Token
        // 前端 common.js 里写的就是 authorization 这个头
        String token = request.getHeader("authorization");

        // ② 没 Token？直接放行
        // 为什么不拦截？因为有些路径不需要登录（比如浏览商铺）
        // 要不要登录，交给后面的 LoginInterceptor 决定
        if (StrUtil.isBlank(token)) {
            return true;
        }

        // ③ 验 JWT，取出 jti
        // 如果 Token 被篡改、或已过期，getJti 返回 null
        String jti = jwtUtil.getJti(token);
        if (StrUtil.isBlank(jti)) {
            return true;  // Token 无效，同样放行，但不写 UserHolder
        }

        // ④ 用 jti 拼 Redis Key，查用户信息
        String key = LOGIN_USER_KEY + jti;
        Map<Object, Object> userMap = stringRedisTemplate.opsForHash().entries(key);

        // ⑤ Redis 里没有？说明会话已过期或已登出
        if (userMap.isEmpty()) {
            return true;  // 放行，但 UserHolder 为空
        }

        // ⑥ 把 Redis 里的 Map 转成 UserDTO 对象
        UserDTO userDTO = BeanUtil.fillBeanWithMap(userMap, new UserDTO(), false);

        // ⑦ 保存到 ThreadLocal，本次请求内随处可取
        // 业务代码通过 UserHolder.getUser() 拿到当前用户
        UserHolder.saveUser(userDTO);

        // ⑧ 续期：用户只要在活跃，会话就延长 30 分钟
        // 这叫「滑动过期」——一直用就一直不过期
        stringRedisTemplate.expire(key, LOGIN_USER_TTL, TimeUnit.MINUTES);

        return true;  // 放行，继续执行后续拦截器和 Controller
    }

    @Override
    public void afterCompletion(...) {
        // 请求结束后清理 ThreadLocal，防止内存泄漏
        // 必须做！Tomcat 线程池复用线程，不清理会读到上一个用户的脏数据
        UserHolder.removeUser();
    }
}
```

**文件 2：`config/MvcConfig.java`**

```java
@Configuration
public class MvcConfig implements WebMvcConfigurer {

    // 改造前：new RefreshTokenInterceptor(stringRedisTemplate)
    // 问题：手动 new 的对象不受 Spring 管理，JwtUtil 注入不进去

    // 改造后：注入 Spring 容器里的 Bean
    @Resource
    private RefreshTokenInterceptor refreshTokenInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // LoginInterceptor：检查 UserHolder 有没有用户，没有就 401
        // 白名单里的路径不检查（商铺、登录接口等）
        registry.addInterceptor(new LoginInterceptor())
                .excludePathPatterns(
                        "/shop/**", "/voucher/**", "/shop-type/**",
                        "/upload/**", "/blog/hot", "/user/code", "/user/login"
                ).order(1);  // order=1，后执行

        // RefreshTokenInterceptor：解析 Token、刷新会话
        registry.addInterceptor(refreshTokenInterceptor)
                .addPathPatterns("/**")   // 所有路径都经过
                .order(0);                // order=0，先执行
    }
}
```

**为什么 order=0 的先执行？**  
先刷新 Token、写入 UserHolder，后面的 LoginInterceptor 才能读到用户。

#### 这两个文件不要动

| 文件 | 原因 |
|------|------|
| `LoginInterceptor.java` | 只检查 UserHolder 有没有值，逻辑不用改 |
| `UserHolder.java` | ThreadLocal 工具类，不用改 |

#### 这一步完成后，怎么验证？

1. 登录，拿到 JWT
2. 带 JWT 访问 `GET /user/me` → 应该返回用户信息（200）
3. 不带 Token 访问 `/user/me` → 401

---

### Step 6：实现登出——让 Token 立刻失效

#### 为什么放最后做？

登出需要两样东西：

- Step 2 的 `JwtUtil.getJti()` — 从 JWT 取出 jti
- Step 4 的 Redis 会话 — 有东西可删

都准备好了，登出只需一行 `DELETE`。

#### 思路

```
用户点登出
  ↓
后端从 Header 取 JWT
  ↓
解析出 jti
  ↓
删除 Redis 里的 login:token:{jti}
  ↓
完成！JWT 虽然还在用户浏览器里，但 Redis 已无会话
  ↓
下次请求：JWT 验签通过 → 查 Redis 为空 → UserHolder 为空 → 401
```

**这就是混合方案解决「纯 JWT 登出困难」的办法。**

#### 做什么？

**文件 1：`service/IUserService.java`** — 加接口

```java
Result logout(String token);
```

**文件 2：`service/impl/UserServiceImpl.java`** — 写实现

```java
    @Override
    public Result logout(String token) {
        // 1. 没传 Token
        if (StrUtil.isBlank(token)) {
            return Result.fail("未登录");
        }

        // 2. 验 JWT，取 jti
        // Token 过期或被篡改，getJti 返回 null
        String jti = jwtUtil.getJti(token);
        if (StrUtil.isBlank(jti)) {
            return Result.fail("Token无效");
        }

        // 3. 删除 Redis 会话——这是登出的核心动作
        // 删完之后，这个 jti 对应的登录态彻底消失
        stringRedisTemplate.delete(LOGIN_USER_KEY + jti);

        return Result.ok();
    }
```

**文件 3：`controller/UserController.java`** — 接请求

```java
    @PostMapping("/logout")
    public Result logout(HttpServletRequest request) {
        // 从请求头取出 JWT，交给 Service 处理
        String token = request.getHeader("authorization");
        return userService.logout(token);
    }
```

#### 这一步完成后，怎么验证？

1. 登录 → 拿 JWT
2. 访问 `/user/me` → 200
3. 调用 `/user/logout` → success
4. 再访问 `/user/me` → **401**（登出成功）

---

## 第 4 课：改动了哪些文件？一张表总结

| 文件 | 新建/修改 | 一句话说明 |
|------|-----------|------------|
| `pom.xml` | 修改 | 加 jjwt 依赖 |
| `application.yaml` | 修改 | 加 jwt 密钥和过期时间 |
| `JwtProperties.java` | **新建** | 读配置 |
| `JwtUtil.java` | **新建** | 签发 / 验签 / 取 jti |
| `RedisConstants.java` | 修改 | TTL 改成 30 分钟 |
| `UserServiceImpl.java` | 修改 | 登录签发 JWT + 登出删 Redis |
| `IUserService.java` | 修改 | 加 logout 接口 |
| `RefreshTokenInterceptor.java` | 修改 | 验 JWT + 查 Redis |
| `MvcConfig.java` | 修改 | 注入拦截器 Bean |
| `UserController.java` | 修改 | 登出接口 |
| `JwtUtilTest.java` | **新建** | 单元测试 |

---

## 第 5 课：怎么测试？

### 5.1 第一层：单元测试（不需要数据库）

**目的：** 只测 JwtUtil 能不能正确签发和验签，排除数据库干扰。

```powershell
$env:JAVA_HOME="J:\CBLFreeProject\12306\.tools\jdk-17"
cd J:\CBLFreeProject\hmdp\hm-dianping
mvn test -Dtest=JwtUtilTest
```

| 测试 | 验证什么 |
|------|----------|
| createAndParseToken | 签发的 Token 能解析出 jti 和 userId |
| parseTamperedTokenReturnsNull | 改掉 Token 一个字符，验签失败 |

### 5.2 第二层：接口测试（完整流程）

**先启动服务：**

| 服务 | 地址 |
|------|------|
| MySQL | 127.0.0.1:3307，库 hmdp |
| Redis | 127.0.0.1:16379，密码 123456 |
| 后端 | 8081 |

**按顺序测这 6 步：**

| 步骤 | 做什么 | 预期 |
|------|--------|------|
| 1 | POST /user/code?phone=13800138000 | 成功，日志里有验证码 |
| 2 | POST /user/login，body 填手机号和验证码 | 返回 eyJ 开头的 JWT |
| 3 | GET /user/me，Header 带 JWT | 200，返回用户信息 |
| 4 | GET /user/me，不带 Header | 401 |
| 5 | POST /user/logout，Header 带 JWT | success |
| 6 | GET /user/me，Header 带同一个 JWT | 401 |

**curl 命令：**

```powershell
# 发验证码
curl -X POST "http://127.0.0.1:8081/user/code?phone=13800138000"

# 登录（验证码看后端日志）
curl -X POST "http://127.0.0.1:8081/user/login" `
  -H "Content-Type: application/json" `
  -d "{\"phone\":\"13800138000\",\"code\":\"你的验证码\"}"

# 复制返回的 data 值，设为 $TOKEN
curl "http://127.0.0.1:8081/user/me" -H "authorization: $TOKEN"

# 登出
curl -X POST "http://127.0.0.1:8081/user/logout" -H "authorization: $TOKEN"

# 登出后再访问
curl -v "http://127.0.0.1:8081/user/me" -H "authorization: $TOKEN"
```

### 5.3 第三层：看 Redis 里发生了什么

```bash
redis-cli -h 127.0.0.1 -p 16379 -a 123456

KEYS login:token:*          # 登录后应该能看到 Key
HGETALL login:token:xxx     # 能看到 id、nickName、icon
TTL login:token:xxx         # 大约 1800 秒（30 分钟）

# 登出后再执行 KEYS，刚才的 Key 应该消失了
```

### 5.4 编译提醒

请用 **JDK 17** 编译。JDK 24 会导致 Lombok 注解处理失败，报一堆 getter 找不到的错误。

---

## 第 6 课：同学常问的问题

**Q：登录成功了，但 /user/me 返回 401？**

按这个顺序排查：

1. 返回的 Token 是不是 `eyJ` 开头？（不是的话，Step 4 可能没改对）
2. Redis 里有没有 `login:token:*`？（没有的话，Redis 可能没连上）
3. Step 5 拦截器改了吗？（没改的话，JWT 无法解析成 jti）
4. Header 名是不是 `authorization`？（大小写要一致）

**Q：登出了为什么还能访问？**

1. 登出请求有没有带 `authorization` 头？
2. 测的是不是**同一个** Token？（重新登录会拿新 Token）
3. Redis 里 Key 删了吗？（`KEYS login:token:*` 看看）

**Q：JWT 和 Redis 到底谁负责什么？**

记住这句话：

> **JWT 负责「票是不是真的」；Redis 负责「这次登录还有没有效、用户是谁」。**

**Q：为什么前端不用改？**

前端本来就是把 Header 里的字符串当 Token 用。改造前是 UUID，改造后是 JWT——对前端来说，都是「一个字符串」，存法、传法完全一样。

---

## 第 7 课：学完之后

- 想深入理解**请求进来后怎么流转**：看 [JWT-Redis混合认证执行流程.md](./JWT-Redis混合认证执行流程.md)
- 想配环境：看 [环境信息.md](../环境信息.md)

---

## 附录：完整链路一图流

```mermaid
sequenceDiagram
    participant 前端
    participant UserServiceImpl
    participant JwtUtil
    participant Redis
    participant RefreshTokenInterceptor
    participant LoginInterceptor
    participant Controller

    Note over 前端,Controller: 登录
    前端->>UserServiceImpl: POST /user/login
    UserServiceImpl->>UserServiceImpl: 验证码OK，生成 jti
    UserServiceImpl->>Redis: HSET login:token:jti 用户信息
    UserServiceImpl->>JwtUtil: createToken(jti, userId)
    JwtUtil-->>UserServiceImpl: JWT
    UserServiceImpl-->>前端: 返回 JWT

    Note over 前端,Controller: 访问受保护接口
    前端->>RefreshTokenInterceptor: GET /user/me + JWT
    RefreshTokenInterceptor->>JwtUtil: getJti(token)
    JwtUtil-->>RefreshTokenInterceptor: jti
    RefreshTokenInterceptor->>Redis: HGETALL login:token:jti
    Redis-->>RefreshTokenInterceptor: 用户信息
    RefreshTokenInterceptor->>RefreshTokenInterceptor: UserHolder.saveUser
    RefreshTokenInterceptor->>LoginInterceptor: 放行
    LoginInterceptor->>LoginInterceptor: UserHolder 有值，放行
    LoginInterceptor->>Controller: 执行 /user/me
    Controller-->>前端: 返回用户信息

    Note over 前端,Controller: 登出
    前端->>UserServiceImpl: POST /user/logout + JWT
    UserServiceImpl->>JwtUtil: getJti(token)
    UserServiceImpl->>Redis: DEL login:token:jti
    UserServiceImpl-->>前端: 成功
```

恭喜你！如果六步都做完、测试都通过，你已经实现了一套完整的 **JWT + Redis 混合认证**，可以写进简历了。
