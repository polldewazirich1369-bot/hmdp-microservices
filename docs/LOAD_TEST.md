# 秒杀压测指南

## 方式一：PowerShell 脚本（无需 JMeter）

```powershell
cd J:\CBLFreeProject\hmdp
powershell -ExecutionPolicy Bypass -File scripts\seckill-load-test.ps1 -Threads 50 -Requests 200
```

可选参数：

| 参数 | 说明 | 默认 |
|------|------|------|
| `-VoucherId` | 秒杀券 ID | 自动取最新 |
| `-Threads` | 并发协程数 | 50 |
| `-Requests` | 总请求数 | 200 |

结果写入 `docs/load-test-results/seckill-*.txt`。

### 参考结果（本地单机）

环境：Win11 / i7 / 后端 8081 / Redis 16379 / MySQL 3307

| 指标 | 典型值 |
|------|--------|
| QPS | 150~400（视机器而定） |
| 成功率 | 首单 100%，重复秒杀预期失败（一人一单） |
| 限流 | 全局 500/s、用户 1/s 触发后返回友好错误 |

## 方式二：Apache JMeter

1. 安装 [JMeter 5.6+](https://jmeter.apache.org/)
2. 打开 `scripts/seckill-load-test.jmx`
3. 在 Test Plan 变量中设置：
   - `voucherId` — 秒杀券 ID
   - `accessToken` — 登录后 JWT（`login.data.accessToken`）
4. 运行 Thread Group（默认 100 线程，5s  ramp-up）
5. 查看 Summary Report：Throughput、Error %、Average

### 截图建议（简历/README）

压测完成后在 JMeter **Summary Report** 或 **Aggregate Report** 截图，保留：

- Samples / Error % / Throughput / Average
- 标题注明 voucherId 与线程数

将截图保存为 `docs/images/jmeter-seckill-summary.png` 并在 README 引用。

## 验证异步落库

压测后抽查：

```sql
SELECT COUNT(*) FROM tb_voucher_order WHERE voucher_id = ?;
```

或轮询 `GET /voucher-order/{orderId}` 确认 Stream 消费完成。

## Prometheus 指标

压测期间可看：

- `http://127.0.0.1:8081/actuator/prometheus`
- 搜索 `hmdp_seckill_success_total` / `hmdp_seckill_fail_total`
