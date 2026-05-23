-- 秒杀演示数据（可选，集成测试也会通过 API 动态创建）
-- 用法: mysql -uroot -proot -P3307 hmdp < sql/03_seckill_demo.sql

INSERT INTO tb_voucher (shop_id, title, sub_title, rules, pay_value, actual_value, type, status, create_time, update_time)
VALUES (1, 'E2E秒杀测试券', '自动化测试', '测试规则', 100, 200, 1, 1, NOW(), NOW());

SET @vid = LAST_INSERT_ID();

INSERT INTO tb_seckill_voucher (voucher_id, stock, begin_time, end_time)
VALUES (@vid, 100, NOW(), DATE_ADD(NOW(), INTERVAL 30 DAY));

SELECT @vid AS voucher_id;
