package com.hmdp.utils;

public class RedisConstants {
    public static final String LOGIN_CODE_KEY = "login:code:";
    public static final Long LOGIN_CODE_TTL = 2L;
    public static final String LOGIN_USER_KEY = "login:token:";
    public static final Long LOGIN_USER_TTL = 15L;
    public static final String LOGIN_REFRESH_KEY = "login:refresh:";
    public static final Long LOGIN_REFRESH_TTL_DAYS = 7L;

    public static final Long CACHE_NULL_TTL = 2L;

    public static final Long CACHE_SHOP_TTL = 30L;
    public static final String CACHE_SHOP_KEY = "cache:shop:";

    public static final String LOCK_SHOP_KEY = "lock:shop:";
    public static final Long LOCK_SHOP_TTL = 10L;

    public static final String LOCK_ORDER_USER_KEY = "lock:order:user:";
    public static final String LOCK_ORDER_CONSUME_KEY = "lock:order:consume:";
    public static final String LOCK_VOUCHER_KEY = "lock:voucher:";
    public static final String LOCK_SHOP_RW_KEY = "lock:shop:rw:";
    public static final String SECKILL_SEMAPHORE_KEY = "seckill:sem:global";
    public static final String WARMUP_LATCH_KEY = "warmup:shop:ready";

    public static final String SECKILL_STOCK_KEY = "seckill:stock:";
    public static final String BLOG_LIKED_KEY = "blog:liked:";
    public static final String FEED_KEY = "feed:";
    public static final String SHOP_GEO_KEY = "shop:geo:";
    public static final String USER_SIGN_KEY = "sign:";

    public static final String CACHE_SHOP_TYPE_KEY = "cache:shop:type:list";
    public static final Long CACHE_SHOP_TYPE_TTL = 30L;
    public static final String CACHE_HOT_SHOP_KEY = "cache:shop:hot:";
    public static final Long CACHE_HOT_SHOP_LOGICAL_TTL = 30L;

    public static final String SHOP_BLOOM_FILTER = "shop:bloom";
    public static final String BLOG_BLOOM_FILTER = "blog:bloom";
    public static final String VOUCHER_BLOOM_FILTER = "voucher:bloom";

    public static final String SHOP_UV_KEY = "shop:uv:";
    public static final String BLOG_UV_KEY = "blog:uv:";

    public static final String BLOG_COLLECT_KEY = "blog:collect:";

    public static final String NOTIFY_UNREAD_KEY = "notify:unread:";

    public static final String SIGN_REWARD_KEY = "sign:reward:";

    public static final String STREAM_ORDERS = "stream.orders";
    public static final String STREAM_ORDERS_DLQ = "stream.orders:dlq";
    public static final String STREAM_ORDERS_GROUP = "g1";
    public static final String STREAM_RETRY_KEY = "stream:retry:";
    public static final int STREAM_MAX_RETRIES = 3;

    public static final String LIMIT_CODE_PHONE_KEY = "limit:code:phone:";
    public static final long LIMIT_CODE_PHONE_SECONDS = 60L;
    public static final String LIMIT_CODE_IP_KEY = "limit:code:ip:";
    public static final int LIMIT_CODE_IP_MAX = 10;
    public static final long LIMIT_CODE_IP_WINDOW_SECONDS = 60L;

    public static final String LIMIT_LOGIN_FAIL_KEY = "limit:login:fail:";
    public static final int LIMIT_LOGIN_FAIL_MAX = 5;
    public static final long LIMIT_LOGIN_FAIL_WINDOW_SECONDS = 60L;

    public static final String LIMIT_SECKILL_USER_KEY = "limit:seckill:user:";
    public static final int LIMIT_SECKILL_USER_MAX = 1;
    public static final long LIMIT_SECKILL_USER_WINDOW_SECONDS = 1L;
    public static final String LIMIT_SECKILL_GLOBAL_KEY = "limit:seckill:global";
    public static final int LIMIT_SECKILL_GLOBAL_MAX = 500;
    public static final long LIMIT_SECKILL_GLOBAL_WINDOW_SECONDS = 1L;
}
