# JMeter Load Test Report

- Run: jmeter-20260529-170615
- Mode: seckill
- Generated: 2026-05-29T17:12:23
- BaseUrl: http://127.0.0.1:9000
- Threads: 100
- DurationSec: 120
- RampUpSec: 20
- Samples: 946661
- QPS: 7894.89
- SuccessRate: 0%
- Avg/P50/P95/P99 ms: 11.15 / 10 / 19 / 38
- JTL: J:\CBLFreeProject\hmdp\docs\load-test-results\jmeter-20260529-170615\seckill.jtl
- HTML: J:\CBLFreeProject\hmdp\docs\load-test-results\jmeter-20260529-170615\html-seckill
- VoucherId: 22

## By Label

| Label | Samples | SuccessRate | Avg ms | P50 | P95 | P99 |
|---|---:|---:|---:|---:|---:|---:|
| seckill | 946661 | 0% | 11.15 | 10 | 19 | 38 |

## Response Messages

| Message | Count |
|---|---:|
| Too Many Requests | 886930 |
| 服务器异常 | 35915 |
| 操作太频繁，请稍后再试 | 23474 |
| 不能重复下单 | 342 |

## Voucher DB Check

| VoucherId | OrderCount | StockLeft |
|---:|---:|---:|
| 22 | 3 | 497 |
