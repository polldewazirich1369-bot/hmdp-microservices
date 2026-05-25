# 黑马点评（魔改版）手动测试清单

> **微服务（默认）**：API 基址请用 `http://127.0.0.1:8080/api`（Nginx → Gateway:9000）或直连 `http://127.0.0.1:9000`。  
> **Legacy 单体**：下文 8081 段落仍适用于 `hm-dianping`。  
> 学习文档：[MICROSERVICES_STUDY_GUIDE.md](./MICROSERVICES_STUDY_GUIDE.md)

本文档汇总项目功能的手动测试清单与详细操作步骤，适用于本地 Windows 环境验收。

---

## 一、测试环境

### 1.1 服务端口（微服务 — 默认）

| 服务 | 地址 | 说明 |
|------|------|------|
| 前端（Nginx） | http://127.0.0.1:8080 | 静态页面 + `/api` → Gateway |
| Gateway | http://127.0.0.1:9000 | 统一 API 入口 |
| user / shop / voucher / social / search | http://127.0.0.1:8081–8085 | 各域服务 |
| 接口文档 | http://127.0.0.1:8081/doc.html … 8085 | Knife4j 各服务独立 |
| 健康检查 | http://127.0.0.1:9000/actuator/health | Gateway 需 UP |
| Nacos | http://127.0.0.1:8848 | 服务列表 |
| MySQL | 127.0.0.1:3307 | 分库 `hmdp_user` 等 + legacy `hmdp` |
| Redis | 127.0.0.1:16379–16381 | 密码 `123456`（×3 节点 RedLock） |

### 1.2 服务端口（legacy 单体）

| 服务 | 地址 | 说明 |
|------|------|------|
| 前端（Nginx） | http://127.0.0.1:8080 | 静态页面 + `/api` 反向代理 |
| 后端（Spring Boot） | http://127.0.0.1:8081 | REST API |
| 接口文档 | http://127.0.0.1:8081/doc.html | Knife4j |
| 健康检查 | http://127.0.0.1:8081/actuator/health | 需返回 `UP` |
| MySQL | 127.0.0.1:3307 | 库名 `hmdp`，账号 `root/root` |
| Redis | 127.0.0.1:16379 | 密码 `123456` |

### 1.3 工具路径（本机示例）

```text
JDK 17    J:\CBLFreeProject\12306\.tools\jdk-17
MySQL     J:\CBLFreeProject\12306\.tools\mysql-8.0\bin\mysql.exe
Redis CLI J:\CBLFreeProject\12306\.tools\redis-5.0\redis-cli.exe
```

### 1.4 数据库迁移（首次或升级后执行）

按顺序在 MySQL 中执行：

```powershell
& "J:\CBLFreeProject\12306\.tools\mysql-8.0\bin\mysql.exe" --host=127.0.0.1 --port=3307 -uroot -proot hmdp < J:\CBLFreeProject\hmdp\sql\02_add_user_role.sql
& "J:\CBLFreeProject\12306\.tools\mysql-8.0\bin\mysql.exe" --host=127.0.0.1 --port=3307 -uroot -proot hmdp < J:\CBLFreeProject\hmdp\sql\04_voucher_order_unique.sql
& "J:\CBLFreeProject\12306\.tools\mysql-8.0\bin\mysql.exe" --host=127.0.0.1 --port=3307 -uroot -proot hmdp < J:\CBLFreeProject\hmdp\sql\05_user_passwords.sql
```

可选秒杀演示数据：

```powershell
& "J:\CBLFreeProject\12306\.tools\mysql-8.0\bin\mysql.exe" --host=127.0.0.1 --port=3307 -uroot -proot hmdp < J:\CBLFreeProject\hmdp\sql\03_seckill_demo.sql
```

---

## 二、启动服务

### 2.1 启动后端

```powershell
$env:JAVA_HOME = "J:\CBLFreeProject\12306\.tools\jdk-17"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
cd J:\CBLFreeProject\hmdp\hm-dianping
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
```

**验收：** 浏览器打开 http://127.0.0.1:8081/actuator/health ，`status` 为 `UP`，且 `db`、`redis` 均为 `UP`。

### 2.2 启动前端 Nginx

```powershell
cd J:\CBLFreeProject\hmdp\nginx-1.18.0
.\nginx.exe
```

**验收：** 打开 http://127.0.0.1:8080/login.html 能看到登录页。

> 修改前端 JS/HTML 后请 **Ctrl+F5** 强制刷新，避免浏览器缓存旧脚本。

---

## 三、测试账号

| 手机号 | 角色 | 密码登录 | 说明 |
|--------|------|----------|------|
| `13686869696` | ADMIN | `123456` | 全部写操作 |
| `13838411438` | MERCHANT | `123456` | 店铺/优惠券/上传 |
| `13456789011` | USER | `123456` | 普通用户（笔记、评论、秒杀下单） |

- **密码登录**：http://127.0.0.1:8080/login2.html
- **验证码登录**：http://127.0.0.1:8080/login.html（开发环境不发真实短信，需从 Redis 读码）

---

## 四、测试清单总览

| # | 模块 | 优先级 | 通过标准 |
|---|------|--------|----------|
| 1 | 服务健康 | P0 | 8080/8081 可访问，health 为 UP |
| 2 | 验证码登录 | P0 | 登录成功，跳转首页，sessionStorage 有 token |
| 3 | 密码登录 | P0 | login2.html 登录成功，获得双 Token |
| 4 | Token 续期 | P1 | Access 过期后自动 refresh，或 `/user/refresh` 可用 |
| 5 | 登出 | P1 | 清除 token，跳转登录页 |
| 6 | RBAC 权限 | P1 | USER 不能发券，MERCHANT/ADMIN 可以 |
| 7 | 个人主页签到 | P1 | 签到后刷新仍显示「今日已签」，连续天数正确 |
| 8 | 笔记浏览/点赞 | P1 | 首页、详情页正常，点赞数变化 |
| 9 | 评论与二级回复 | P1 | 发评论、回复 parentId 正常展示 |
| 10 | Nginx 代理链路 | P0 | 8080/api 走通登录→笔记→评论 |
| 11 | 秒杀下单 | P1 | 抢购成功，订单可查，库存减少 |
| 12 | 底部 Tab 导航 | P2 | 地图、消息页可进入 |
| 13 | 附近店铺（GEO） | P2 | map.html 能列出附近商户 |
| 14 | 自动化测试 | P1 | `mvn test` 全部通过 |

---

## 五、详细测试步骤

### 5.1 验证码登录

**页面：** http://127.0.0.1:8080/login.html

1. 输入手机号 `13456789011`，点击「发送验证码」。
2. 在 PowerShell 读取 Redis 中的验证码（**只复制 6 位数字**，不要粘贴整行命令）：

   ```powershell
   Invoke-RestMethod -Method Post "http://127.0.0.1:8081/user/code?phone=13456789011"
   & "J:\CBLFreeProject\12306\.tools\redis-5.0\redis-cli.exe" -p 16379 -a 123456 GET "login:code:13456789011"
   ```

3. 若返回 `(nil)`，说明验证码未写入或已过期（TTL 2 分钟），请重新发送后再查。
4. 勾选用户协议，将验证码填入输入框，点击「登录」。
5. 应跳转到首页 `index.html`。

**验收：**

- 浏览器 DevTools → Application → Session Storage 中存在 `token` 和 `refreshToken`。
- 调用接口：

  ```powershell
  $token = "<粘贴 accessToken>"
  Invoke-RestMethod "http://127.0.0.1:8081/user/me" -Headers @{ authorization = $token }
  ```

  应返回当前用户信息。

---

### 5.2 密码登录

**页面：** http://127.0.0.1:8080/login2.html

1. 输入手机号 `13456789011`，密码 `123456`。
2. 勾选用户协议，点击「登录」。
3. 应跳转到首页。

**API 直测（可选）：**

```powershell
$body = '{"phone":"13456789011","password":"123456"}'
Invoke-RestMethod -Method Post "http://127.0.0.1:8081/user/login" -ContentType "application/json" -Body $body
```

**异常用例：**

| 操作 | 期望结果 |
|------|----------|
| 错误密码 | 提示「手机号或密码错误」 |
| 未设置密码的账号 | 提示「该账号未设置密码，请使用验证码登录」 |
| 1 分钟内连续错 5 次 | 提示「登录失败次数过多，请稍后再试」 |

---

### 5.3 Refresh Token 续期

**方式 A：接口手动刷新**

1. 用任意方式登录，记录 `accessToken` 与 `refreshToken`。
2. 调用：

   ```powershell
   $body = '{"refreshToken":"<refreshToken>"}'
   Invoke-RestMethod -Method Post "http://127.0.0.1:8081/user/refresh" -ContentType "application/json" -Body $body
   ```

3. 应返回新的 `accessToken` 和 `refreshToken`（Refresh Token 轮换）。

**方式 B：前端自动续期**

1. 登录后打开任意需鉴权页面（如个人主页）。
2. 在 DevTools → Network 中，将某请求的 `authorization` 改为无效值，或等待 Access Token 过期（15 分钟）。
3. 再次发起请求，应看到先请求 `/user/refresh`，再重试原请求。

---

### 5.4 登出

**页面：** http://127.0.0.1:8080/info.html（需先登录）

1. 点击右上角「退出登录」。
2. 应跳转到登录页，`sessionStorage` 中 `token`、`refreshToken` 被清除。

---

### 5.5 RBAC 角色权限

**正确接口地址（任选其一）：**

| 方式 | 普通券 | 秒杀券 |
|------|--------|--------|
| 经 Nginx | `POST http://127.0.0.1:8080/api/voucher` | `POST http://127.0.0.1:8080/api/voucher/seckill` |
| 直连后端 | `POST http://127.0.0.1:8081/voucher` | `POST http://127.0.0.1:8081/voucher/seckill` |
| 前端页面 | 店铺详情页 →「发布优惠券」 | 同上，选择秒杀券 |

> **常见 404 原因：** 请求发到了 `http://127.0.0.1:8080/voucher`（缺少 `/api`）。Nginx 已兼容该路径，修改配置后需 `nginx -s reload`。

**MERCHANT 发券（应成功）**

1. 密码登录 `13838411438` / `123456`。
2. **方式 A（推荐）：** 打开店铺详情 http://127.0.0.1:8080/shop-detail.html?id=1 ，点击「发布优惠券」，填写表单提交。
3. **方式 B：** 打开接口文档 http://127.0.0.1:8081/doc.html ，在右上角 **Authorize** 填入 Access Token，调用 `POST /voucher/seckill` 或 `POST /voucher`。

**PowerShell 示例（秒杀券）：**

```powershell
$login = Invoke-RestMethod -Method Post "http://127.0.0.1:8081/user/login" -ContentType "application/json" -Body '{"phone":"13838411438","password":"123456"}'
$token = $login.data.accessToken
$body = '{"shopId":1,"title":"测试秒杀券","subTitle":"demo","payValue":100,"actualValue":200,"stock":50,"beginTime":"2026-01-01T00:00:00","endTime":"2026-12-31T23:59:59"}'
Invoke-RestMethod -Method Post "http://127.0.0.1:8081/voucher/seckill" -ContentType "application/json" -Headers @{ authorization = $token } -Body $body
```

**USER 发券（应失败）**

1. 登录 `13456789011`。
2. 用该用户 Token 调用 `POST /voucher/seckill`，应返回 **403**（权限不足），不是 404。

---

### 5.6 每日签到（BitMap）

**页面：** http://127.0.0.1:8080/info.html

1. 登录普通用户 `13456789011`。
2. 在个人主页找到「每日签到」卡片，点击「签到」。
3. 应提示「签到成功」，按钮变为「今日已签」，连续天数 ≥ 1。
4. **刷新页面（F5 或 Ctrl+F5）**，状态应保持「今日已签」，连续天数不变。

**Redis 验收（可选）：**

```powershell
# userId=4 对应 13456789011，年月按当前月份
& "J:\CBLFreeProject\12306\.tools\redis-5.0\redis-cli.exe" -p 16379 -a 123456 GETBIT "sign:4:202605" 19
```

当天 bit 位（dayOfMonth - 1）应为 `1`。

**API 验收：**

```powershell
Invoke-RestMethod "http://127.0.0.1:8081/user/sign/count" -Headers @{ authorization = $token }
# 期望: continuousCount >= 1, signedToday = true
```

---

### 5.7 笔记浏览与点赞

1. 登录后访问首页 http://127.0.0.1:8080/index.html ，应看到笔记列表。
2. 点击任意笔记进入详情页。
3. 点击点赞，点赞数 +1；再次点击取消点赞。

---

### 5.8 评论与二级回复

**页面：** 笔记详情页（如 blog id=4）

1. 在评论区输入内容并发送，列表出现新评论。
2. 对某条评论点击「回复」，输入回复内容。
3. 回复应嵌套显示在原评论下方（二级评论）。

**API 直测（可选）：**

```powershell
# 一级评论
$body = '{"blogId":4,"content":"手动测试评论"}'
Invoke-RestMethod -Method Post "http://127.0.0.1:8081/blog-comments" -ContentType "application/json" -Body $body -Headers @{ authorization = $token }

# 二级回复（parentId 为上一级评论 id）
$body = '{"blogId":4,"parentId":1,"content":"这是回复"}'
Invoke-RestMethod -Method Post "http://127.0.0.1:8081/blog-comments" -ContentType "application/json" -Body $body -Headers @{ authorization = $token }
```

---

### 5.9 Nginx 代理全链路（登录 → 笔记 → 评论）

**脚本一键执行：**

```powershell
cd J:\CBLFreeProject\hmdp
.\scripts\nginx-e2e.ps1
```

**期望输出：** 末尾打印 `PASS: nginx 8080/api proxy chain works`。

**手动等效步骤：**

1. `POST http://127.0.0.1:8080/api/user/code?phone=13456789011`
2. Redis 取验证码 → `POST http://127.0.0.1:8080/api/user/login`
3. `GET http://127.0.0.1:8080/api/blog/4`
4. 带 Token `POST http://127.0.0.1:8080/api/blog-comments`

---

### 5.10 秒杀下单

**页面：** 进入任意店铺详情 → 找到「限时抢购」券

1. 用普通用户 `13456789011` 登录。
2. 打开店铺详情（如 shop id=1）：http://127.0.0.1:8080/shop-detail.html?id=1
3. 找到秒杀券，在活动时间内点击「限时抢购」。
4. 应提示抢购成功或进入订单查询。

**验收：**

- 券库存减少。
- 可通过 `GET /voucher-order/{id}` 或数据库 `tb_voucher_order` 查到订单。

**脚本压测（可选）：** 见 [LOAD_TEST.md](./LOAD_TEST.md)

---

### 5.11 底部 Tab 导航

**页面：** 任意带底部栏的页面（首页、个人页等）

| Tab | 期望跳转 |
|-----|----------|
| 首页 | index.html |
| 笔记 | 对应笔记页 |
| 地图 | map.html（附近店铺 GEO） |
| 消息 | message.html（消息列表占位页） |
| 我的 | info.html |

点击「地图」「消息」应能正常进入，不应无响应。

---

### 5.12 附近店铺（GEO）

**页面：** http://127.0.0.1:8080/map.html

1. 登录后进入地图页。
2. 选择店铺类型（可选），点击查询。
3. 应返回按距离排序的店铺列表。

---

## 六、自动化测试

### 6.1 运行全部用例

```powershell
cd J:\CBLFreeProject\hmdp\hm-dianping
mvn test
```

**当前规模：** 约 27 个用例（含密码登录、Refresh Token、秒杀 E2E、RBAC、限流、二级评论等）。

### 6.2 仅跑指定用例（避免全量卡住）

PowerShell 中 `-Dtest` 参数需加引号：

```powershell
# 密码登录
mvn test "-Dtest=PasswordLoginWebTest"

# Refresh Token
mvn test "-Dtest=AuthRefreshWebTest"

# 秒杀 E2E（依赖 MySQL + Redis）
mvn test "-Dtest=SeckillE2ETest"

# 二级评论
mvn test "-Dtest=BlogCommentsNestedWebTest"
```

### 6.3 覆盖率报告

```powershell
mvn test jacoco:report
# 报告: target/site/jacoco/index.html
```

---

## 七、常见问题

| 现象 | 原因 | 处理 |
|------|------|------|
| Redis 验证码 `(nil)` | 未先发送验证码，或已过期 | 先点「发送验证码」，2 分钟内查询 |
| 验证码框粘贴了 PowerShell 命令 | 误粘贴整行命令 | 只填 6 位数字 |
| 签到刷新后归零 | 后端未重启到最新版 | 重启后端，Ctrl+F5 刷新页面 |
| 密码登录失败 | 未执行 `05_user_passwords.sql` | 执行迁移脚本或手动 UPDATE 密码 |
| MERCHANT 发券 404 | 请求 URL 未走 `/api` 或路径写错 | 用 `/api/voucher/seckill` 或直连 8081；重启 Nginx |
| `mvn test` 很久像卡住 | Spring Boot 测试启动慢 | 改用 `-Dtest=单个测试类` |
| 8081 端口占用 | 旧 Java 进程未退出 | `netstat -ano \| findstr :8081` 后 `taskkill /PID <pid> /F` |
| PowerShell `&&` 报错 | Windows PS 不支持 | 改用分号 `;` 分行执行 |

---

## 八、快速验收路径（15 分钟）

适合改完代码后的冒烟测试：

1. [ ] http://127.0.0.1:8081/actuator/health → UP
2. [ ] login2.html 密码登录 `13456789011` / `123456` → 进首页
3. [ ] info.html 签到 → 刷新仍显示已签
4. [ ] 打开笔记详情 → 发评论 → 回复一条
5. [ ] 运行 `.\scripts\nginx-e2e.ps1` → PASS
6. [ ] `mvn test "-Dtest=PasswordLoginWebTest,AuthRefreshWebTest"` → BUILD SUCCESS
7. [ ] 首页搜索「茶」→ shop-list 有结果
8. [ ] info-edit.html 保存昵称/城市 → 刷新仍保留
9. [ ] 店铺详情普通券「立即领取」→ my-vouchers.html 可见
10. [ ] 秒杀后订单轮询 → 模拟支付 → 「去使用」核销

### 新增业务功能（第二阶段）

11. [ ] `blog-edit.html?id=` 编辑笔记；info / blog-detail 删除笔记
12. [ ] 我的券包：已支付券「去使用」；商户中心输入订单号核销
13. [ ] info 页粉丝 Tab、收藏 Tab；资料编辑上传头像
14. [ ] 连续签到 7 天获得积分；首页搜索跳转 search-result（店铺+笔记 Tab）
15. [ ] 商户中心展示券数/核销数/UV（需执行 `sql/07_shop_owner.sql`）

全部通过即可认为核心链路正常。
