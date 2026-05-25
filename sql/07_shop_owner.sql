-- 店铺归属商户
ALTER TABLE tb_shop ADD COLUMN owner_id bigint(20) UNSIGNED NULL DEFAULT NULL COMMENT '商户用户id' AFTER type_id;

-- 绑定测试商户（user id=2, 13838411438）管理前 3 家店铺
UPDATE tb_shop SET owner_id = 2 WHERE id IN (1, 2, 3);
