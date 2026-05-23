-- 开发/测试账号密码（明文均为 123456，使用 PasswordEncoder.encodeForSeed 加密）
UPDATE tb_user SET password = 'hmdp_dev_seed_salt_v1@f8449db2b237c20fd2aa10909a6bdbd4'
WHERE phone IN ('13686869696', '13838411438', '13456789011');
