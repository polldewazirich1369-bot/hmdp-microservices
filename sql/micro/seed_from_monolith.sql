-- 从单体库 hmdp 复制数据到分库（Docker 初始化 hmdp.sql 后执行）
-- 用法: mysql -h127.0.0.1 -P3307 -uroot -proot < sql/micro/seed_from_monolith.sql

USE hmdp_user;
CREATE TABLE IF NOT EXISTS tb_user LIKE hmdp.tb_user;
INSERT IGNORE INTO tb_user SELECT * FROM hmdp.tb_user;
CREATE TABLE IF NOT EXISTS tb_user_info LIKE hmdp.tb_user_info;
INSERT IGNORE INTO tb_user_info SELECT * FROM hmdp.tb_user_info;
CREATE TABLE IF NOT EXISTS tb_sign LIKE hmdp.tb_sign;
INSERT IGNORE INTO tb_sign SELECT * FROM hmdp.tb_sign;

USE hmdp_shop;
CREATE TABLE IF NOT EXISTS tb_shop LIKE hmdp.tb_shop;
INSERT IGNORE INTO tb_shop SELECT * FROM hmdp.tb_shop;
CREATE TABLE IF NOT EXISTS tb_shop_type LIKE hmdp.tb_shop_type;
INSERT IGNORE INTO tb_shop_type SELECT * FROM hmdp.tb_shop_type;

USE hmdp_voucher;
CREATE TABLE IF NOT EXISTS tb_voucher LIKE hmdp.tb_voucher;
INSERT IGNORE INTO tb_voucher SELECT * FROM hmdp.tb_voucher;
CREATE TABLE IF NOT EXISTS tb_seckill_voucher LIKE hmdp.tb_seckill_voucher;
INSERT IGNORE INTO tb_seckill_voucher SELECT * FROM hmdp.tb_seckill_voucher;
CREATE TABLE IF NOT EXISTS tb_voucher_order LIKE hmdp.tb_voucher_order;
INSERT IGNORE INTO tb_voucher_order SELECT * FROM hmdp.tb_voucher_order;

USE hmdp_social;
CREATE TABLE IF NOT EXISTS tb_blog LIKE hmdp.tb_blog;
INSERT IGNORE INTO tb_blog SELECT * FROM hmdp.tb_blog;
CREATE TABLE IF NOT EXISTS tb_blog_comments LIKE hmdp.tb_blog_comments;
INSERT IGNORE INTO tb_blog_comments SELECT * FROM hmdp.tb_blog_comments;
CREATE TABLE IF NOT EXISTS tb_follow LIKE hmdp.tb_follow;
INSERT IGNORE INTO tb_follow SELECT * FROM hmdp.tb_follow;
CREATE TABLE IF NOT EXISTS tb_notify (
  id bigint unsigned NOT NULL AUTO_INCREMENT,
  user_id bigint unsigned NOT NULL,
  type varchar(32) NOT NULL,
  content varchar(512) NOT NULL,
  ref_id bigint DEFAULT NULL,
  read_flag tinyint(1) DEFAULT 0,
  create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
