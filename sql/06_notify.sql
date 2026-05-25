-- 消息通知表
CREATE TABLE IF NOT EXISTS `tb_notify` (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint(20) UNSIGNED NOT NULL COMMENT '接收用户',
  `type` varchar(32) NOT NULL COMMENT 'LIKE/COMMENT/FOLLOW/SECKILL/SYSTEM',
  `content` varchar(512) NOT NULL COMMENT '通知内容',
  `ref_id` bigint(20) UNSIGNED NULL DEFAULT NULL COMMENT '关联业务 id',
  `read_flag` tinyint(1) NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
