# JMeter Load Test Report

- Run: jmeter-20260529-141755
- Mode: seckill
- Generated: 2026-05-29T14:18:23
- BaseUrl: http://127.0.0.1:9000
- Threads: 5
- DurationSec: 8
- RampUpSec: 2
- Samples: 6576
- QPS: 830.62
- SuccessRate: 0.08%
- Avg/P50/P95/P99 ms: 4.63 / 4 / 10 / 15
- JTL: J:\CBLFreeProject\hmdp\docs\load-test-results\jmeter-20260529-141755\seckill.jtl
- HTML: J:\CBLFreeProject\hmdp\docs\load-test-results\jmeter-20260529-141755\html-seckill
- VoucherId: 19

## By Label

| Label | Samples | SuccessRate | Avg ms | P50 | P95 | P99 |
|---|---:|---:|---:|---:|---:|---:|
| login | 5 | 100% | 25.2 | 19 | 56 | 56 |
| seckill | 6571 | 0% | 4.62 | 4 | 10 | 14 |

## Response Messages

| Message | Count |
|---|---:|
| Too Many Requests | 3131 |
| 服务器异常 | 2020 |
| 操作太频繁，请稍后再试 | 1396 |
| 不能重复下单 | 24 |
| OK | 5 |

## Voucher DB Check

| VoucherId | OrderCount | StockLeft |
|---:|---:|---:|
| 19 | 3 | 47 |
