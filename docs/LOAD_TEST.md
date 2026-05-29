# 性能压测指南

本项目提供两类压测：

- **混合全链路压测**：覆盖店铺、笔记、搜索、订单、秒杀等典型流量，用于生成可复现的 QPS、P95/P99、成功率和失败分类报告。
- **秒杀专项压测**：聚焦 `POST /voucher-order/seckill/{id}`，用于验证限流、一人一单、库存不足和异步落库。

压测前先启动微服务全套环境：

```powershell
cd J:\CBLFreeProject\hmdp
powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1
```

## 1. 混合全链路压测

推荐先跑这一项，它更接近真实访问流量。

```powershell
cd J:\CBLFreeProject\hmdp
powershell -ExecutionPolicy Bypass -File scripts\mixed-load-test.ps1 `
  -BaseUrl http://127.0.0.1:9000 `
  -Threads 50 `
  -Requests 1000 `
  -WarmupRequests 100
```

常用参数：

| 参数 | 说明 | 默认 |
|---|---|---|
| `-BaseUrl` | 压测入口，推荐 Gateway | `http://127.0.0.1:9000` |
| `-Threads` | 并发 worker 数 | `50` |
| `-Requests` | 正式压测请求数 | `1000` |
| `-WarmupRequests` | 预热请求数 | `100` |
| `-ShopId` | 指定店铺 ID；不传则自动从店铺列表取第一个 | `0` |
| `-BlogId` | 指定笔记 ID；不传则自动从热门笔记取第一个 | `0` |
| `-VoucherId` | 指定秒杀券 ID；不传则尝试从店铺券列表取第一个 | `0` |
| `-SearchKeyword` | 搜索关键词 | `咖啡` |
| `-SkipWarmup` | 跳过预热阶段 | `false` |

脚本会输出：

- 总 QPS
- 总成功率
- 平均耗时、P50、P95、P99
- 分接口样本数、成功率、P95/P99
- 失败分类：`limited`、`duplicate`、`stock`、`auth`、`http_error`、`server_error`、`business_fail`

报告自动保存到：

```text
docs/load-test-results/mixed-YYYYMMDD-HHmmss.json
docs/load-test-results/mixed-YYYYMMDD-HHmmss.md
```

## 2. 秒杀专项压测

秒杀专项脚本保留，用于单独验证高并发下单入口。

```powershell
cd J:\CBLFreeProject\hmdp
powershell -ExecutionPolicy Bypass -File scripts\seckill-load-test.ps1 -Threads 50 -Requests 200
```

可选参数：

| 参数 | 说明 | 默认 |
|---|---|---|
| `-VoucherId` | 秒杀券 ID | 自动取最新 |
| `-Threads` | 并发协程数 | `50` |
| `-Requests` | 总请求数 | `200` |

结果写入：

```text
docs/load-test-results/seckill-*.txt
```

## 3. 基线、优化、复测流程

每次做性能优化时按同一组参数执行：

```powershell
# 1. 基线
powershell -ExecutionPolicy Bypass -File scripts\mixed-load-test.ps1 -Threads 50 -Requests 1000

# 2. 修改代码并重启服务
powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1 -SkipDocker -SkipBuild -Restart

# 3. 复测
powershell -ExecutionPolicy Bypass -File scripts\mixed-load-test.ps1 -Threads 50 -Requests 1000
```

记录对比时至少保留：

| 指标 | 说明 |
|---|---|
| 总 QPS | 混合流量整体吞吐 |
| 总成功率 | HTTP 成功且业务 `success=true` 的比例 |
| 总 P95/P99 | 用户侧长尾延迟 |
| `search` P95/P99 | 搜索聚合优化前后重点观察 |
| `seckill` 失败分类 | 区分限流、重复下单、库存不足 |

不要在 README 或简历里写未经本机报告证明的固定 QPS 数字。推荐引用报告文件和测试参数。

## 4. 数据一致性抽查

压测后抽查秒杀订单：

```sql
SELECT COUNT(*) FROM tb_voucher_order WHERE voucher_id = ?;
```

并确认：

- 订单数不超过秒杀券库存。
- 重复下单被归类为 `duplicate` 或业务失败。
- 限流触发时被归类为 `limited`。
- `GET /voucher-order/{orderId}` 能查到异步落库后的订单。

## 5. Prometheus 指标

压测期间可查看各服务指标：

```text
http://127.0.0.1:8083/actuator/prometheus
http://127.0.0.1:8085/actuator/prometheus
```

重点搜索：

- `hmdp_seckill_success_total`
- `hmdp_seckill_fail_total`
- `hmdp_search_latency_seconds`
- `hmdp_search_fail_total`
- `hmdp_search_degraded_total`

其中 `hmdp_search_latency_seconds` 用于观察 `search-service` 并行聚合优化后的耗时分布。
