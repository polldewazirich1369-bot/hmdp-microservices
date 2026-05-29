# JMeter Load Test Report

- Run: jmeter-20260529-170615
- Mode: mixed
- Generated: 2026-05-29T17:08:31
- BaseUrl: http://127.0.0.1:9000
- Threads: 100
- DurationSec: 120
- RampUpSec: 20
- Samples: 141843
- QPS: 1180.8
- SuccessRate: 91.65%
- Avg/P50/P95/P99 ms: 77.41 / 11 / 458 / 1197
- JTL: J:\CBLFreeProject\hmdp\docs\load-test-results\jmeter-20260529-170615\mixed.jtl
- HTML: J:\CBLFreeProject\hmdp\docs\load-test-results\jmeter-20260529-170615\html-mixed
- VoucherId: 22

## By Label

| Label | Samples | SuccessRate | Avg ms | P50 | P95 | P99 |
|---|---:|---:|---:|---:|---:|---:|
| blog-collect | 11810 | 100% | 411.21 | 430 | 1272 | 1751 |
| blog-detail | 11872 | 100% | 409.16 | 431 | 1277 | 1740 |
| blog-hot | 23722 | 100% | 20.61 | 20 | 28 | 33 |
| order-my | 11945 | 100% | 5.86 | 6 | 8 | 9 |
| search | 23687 | 100% | 5.68 | 5 | 8 | 10 |
| seckill | 11848 | 0.03% | 9.47 | 9 | 12 | 16 |
| shop-detail | 35269 | 100% | 11.05 | 11 | 14 | 16 |
| shop-list | 11690 | 100% | 6.09 | 6 | 8 | 10 |

## Response Messages

| Message | Count |
|---|---:|
| OK | 129998 |
| 操作太频繁，请稍后再试 | 11499 |
| 不能重复下单 | 346 |

## Voucher DB Check

| VoucherId | OrderCount | StockLeft |
|---:|---:|---:|
| 22 | 3 | 497 |
