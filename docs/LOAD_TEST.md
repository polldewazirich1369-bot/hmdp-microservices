# 性能压测指南

本项目正式性能压测使用 **Apache JMeter 非 GUI 模式**。原 `scripts/mixed-load-test.ps1` 保留为轻量链路验证脚本，不再作为系统真实性能上限依据，因为它会为每个请求启动 `curl.exe` 子进程，客户端开销很高。

压测前先启动完整微服务环境：

```powershell
cd J:\CBLFreeProject\hmdp
powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1
```

## 1. JMeter 正式压测

统一入口：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\run-jmeter-load-test.ps1 `
  -Mode mixed `
  -BaseUrl http://127.0.0.1:9000 `
  -Threads 100 `
  -DurationSec 120 `
  -RampUpSec 20
```

脚本不会联网下载 JMeter。推荐下载 Apache JMeter 5.6.3，并使用 `-JMeterHome` 指向解压目录：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\run-jmeter-load-test.ps1 `
  -Mode mixed `
  -JMeterHome D:\apache-jmeter-5.6.3
```

如果项目根目录存在 `apache-jmeter-5.6.3.zip`，脚本也会自动解压到 `.tools/jmeter/` 并复用本地解压结果。

常用参数：

| 参数 | 说明 | 默认 |
|---|---|---|
| `-Mode` | `mixed`、`seckill` 或 `all` | `mixed` |
| `-BaseUrl` | 压测入口，推荐 Gateway | `http://127.0.0.1:9000` |
| `-Threads` | JMeter 并发线程数 | `100` |
| `-DurationSec` | 持续压测时长 | `120` |
| `-RampUpSec` | 线程启动爬坡时间 | `20` |
| `-VoucherId` | 指定秒杀券 ID；不传则自动创建 | `0` |
| `-VoucherStock` | 自动创建秒杀券库存 | `500` |
| `-SearchKeyword` | 搜索关键词 | `tea` |
| `-JMeterHome` | 使用本机已有 JMeter | 空 |

报告输出目录：

```text
docs/load-test-results/jmeter-YYYYMMDD-HHmmss/
```

其中：

- `mixed-summary.md` 或 `seckill-summary.md`：仓库内保留的摘要报告。
- `mixed.jtl`、`seckill.jtl`：JMeter 原始采样结果，本地生成但不提交。
- `html-mixed/`、`html-seckill/`：JMeter HTML Dashboard，本地生成但不提交。
- 摘要报告会包含响应消息分布；涉及秒杀券时，还会追加数据库订单数和剩余库存校验。

## 2. 混合全链路压测

`mixed` 模式覆盖典型用户访问路径：

- 店铺详情、店铺列表
- 热门博客、博客详情
- 搜索聚合接口
- 我的订单、收藏博客
- 秒杀下单

脚本会在压测前少量预登录测试用户，并把 `accessToken` 写入本地 `users.csv`；JMeter 线程直接复用 token，避免正式压测时大量线程同时登录触发登录限流，污染业务接口指标。

示例：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\run-jmeter-load-test.ps1 `
  -Mode mixed `
  -Threads 100 `
  -DurationSec 120 `
  -RampUpSec 20 `
  -SearchKeyword tea
```

重点观察：

| 指标 | 说明 |
|---|---|
| Throughput / QPS | 混合流量整体吞吐 |
| Error % | HTTP 失败 + 业务 `success=false` |
| P95 / P99 | 用户侧长尾延迟 |
| `search` P95/P99 | 搜索并行聚合优化重点指标 |
| `seckill` Error % | 限流、重复下单、库存不足等业务失败占比 |

## 3. 秒杀专项压测

`seckill` 模式只压测：

```text
POST /voucher-order/seckill/{voucherId}
```

示例：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\run-jmeter-load-test.ps1 `
  -Mode seckill `
  -Threads 200 `
  -DurationSec 60 `
  -RampUpSec 10 `
  -VoucherStock 500
```

如果不传 `-VoucherId`，脚本会先用商户账号创建新的秒杀券，并初始化 Redis 中的秒杀库存键，避免复用旧券导致数据污染。

压测后建议抽查订单数：

```sql
SELECT COUNT(*) FROM hmdp_voucher.tb_voucher_order WHERE voucher_id = ?;
```

订单数不应超过秒杀券库存；重复下单、一人一单、限流、库存不足会在 JMeter 中被标记为失败样本。

## 4. 基线与复测流程

每次做性能优化时，使用同一组 JMeter 参数：

```powershell
# 1. 基线
powershell -ExecutionPolicy Bypass -File scripts\run-jmeter-load-test.ps1 `
  -Mode mixed -Threads 100 -DurationSec 120 -RampUpSec 20

# 2. 修改代码并重启服务
powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1 -SkipDocker -SkipBuild -Restart

# 3. 复测
powershell -ExecutionPolicy Bypass -File scripts\run-jmeter-load-test.ps1 `
  -Mode mixed -Threads 100 -DurationSec 120 -RampUpSec 20
```

报告中至少保留：

- 测试参数：线程数、持续时间、爬坡时间、入口地址。
- 总 QPS、成功率、P95/P99。
- 搜索场景 P95/P99。
- 秒杀场景错误率与失败原因。
- Prometheus 指标截图或关键值。

不要在 README 或简历中写未经 JMeter 报告证明的固定 QPS 数字。推荐引用报告文件、测试参数和本机环境。

## 5. Prometheus 指标

压测期间可查看：

```text
http://127.0.0.1:8083/actuator/prometheus
http://127.0.0.1:8085/actuator/prometheus
```

重点指标：

- `hmdp_seckill_success_total`
- `hmdp_seckill_fail_total`
- `hmdp_search_latency_seconds`
- `hmdp_search_fail_total`
- `hmdp_search_degraded_total`

其中 `hmdp_search_latency_seconds` 用于观察搜索服务并行聚合优化后的耗时分布。

## Search-only A/B Benchmark

`-Mode search` is reserved for the search BFF serial-vs-parallel comparison. It only sends:

```text
GET /search?q={SearchKeyword}
```

Run the serial baseline by restarting `hmdp-search-service` with:

```properties
hmdp.search.parallel-enabled=false
```

Then run the optimized round with:

```properties
hmdp.search.parallel-enabled=true
```

Use the same JMeter parameters for both rounds, for example `100` threads, `120` seconds and `20` seconds ramp-up. The script writes `search-summary.md` for each run, and the final comparison report should be saved as `docs/load-test-results/search-ab-YYYYMMDD-HHmmss.md`.

The search route has a Gateway Sentinel rule of `300` QPS, so `-Mode search` uses `-SearchTargetQps 240` by default. This keeps the A/B run under the Gateway limiter and measures the search aggregation implementation instead of `429 Too Many Requests`.
