-- 用户角色字段：USER / MERCHANT / ADMIN
ALTER TABLE tb_user ADD COLUMN role varchar(20) NOT NULL DEFAULT 'USER' COMMENT '用户角色' AFTER icon;

-- 测试账号角色分配（可按需调整）
UPDATE tb_user SET role = 'ADMIN' WHERE id = 1;
UPDATE tb_user SET role = 'MERCHANT' WHERE id = 2;
