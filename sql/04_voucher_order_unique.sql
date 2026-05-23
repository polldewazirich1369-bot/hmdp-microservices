-- 秒杀订单幂等：同一用户同一券只能下一单
ALTER TABLE tb_voucher_order
    ADD UNIQUE INDEX uk_user_voucher (user_id, voucher_id);
