# JMeter Load Test Report

- Run: jmeter-20260529-141755
- Mode: mixed
- Generated: 2026-05-29T14:18:09
- BaseUrl: http://127.0.0.1:9000
- Threads: 5
- DurationSec: 8
- RampUpSec: 2
- Samples: 2488
- QPS: 314.18
- SuccessRate: 92.93%
- Avg/P50/P95/P99 ms: 12.97 / 11 / 23 / 28
- JTL: J:\CBLFreeProject\hmdp\docs\load-test-results\jmeter-20260529-141755\mixed.jtl
- HTML: J:\CBLFreeProject\hmdp\docs\load-test-results\jmeter-20260529-141755\html-mixed
- VoucherId: 19

## By Label

| Label | Samples | SuccessRate | Avg ms | P50 | P95 | P99 |
|---|---:|---:|---:|---:|---:|---:|
| blog-collect | 215 | 100% | 16.77 | 16 | 21 | 25 |
| blog-detail | 192 | 100% | 18.77 | 18 | 25 | 35 |
| blog-hot | 401 | 100% | 22.13 | 22 | 28 | 31 |
| login | 5 | 100% | 21.6 | 16 | 46 | 46 |
| order-my | 203 | 100% | 7.14 | 7 | 10 | 11 |
| search | 430 | 100% | 8.07 | 7 | 12 | 19 |
| seckill | 179 | 1.68% | 10.54 | 10 | 17 | 21 |
| shop-detail | 646 | 100% | 11.8 | 11 | 15 | 20 |
| shop-list | 217 | 100% | 7.61 | 7 | 10 | 12 |

## Response Messages

| Message | Count |
|---|---:|
| OK | 2312 |
| 操作太频繁，请稍后再试 | 159 |
| 不能重复下单 | 17 |

## Voucher DB Check

| VoucherId | OrderCount | StockLeft |
|---:|---:|---:|
| 19 | 3 | 47 |
