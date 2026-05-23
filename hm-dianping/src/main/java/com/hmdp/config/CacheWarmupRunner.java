package com.hmdp.config;

import com.hmdp.entity.SeckillVoucher;
import com.hmdp.entity.Shop;
import com.hmdp.entity.ShopType;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IShopService;
import com.hmdp.service.IShopTypeService;
import com.hmdp.utils.CacheClient;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;

@Slf4j
@Component
public class CacheWarmupRunner implements ApplicationRunner {

    private static final int HOT_SHOP_LIMIT = 10;

    @Resource
    private IShopService shopService;
    @Resource
    private IShopTypeService shopTypeService;
    @Resource
    private ISeckillVoucherService seckillVoucherService;
    @Resource
    private CacheClient cacheClient;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private RedissonClient redissonClient;

    @Override
    public void run(ApplicationArguments args) {
        warmupShopTypes();
        warmupHotShops();
        warmupShopGeo();
        warmupShopBloomFilter();
        warmupSeckillStock();
        log.info("缓存预热完成");
    }

    private void warmupShopTypes() {
        List<ShopType> types = shopTypeService.query().orderByAsc("sort").list();
        if (types.isEmpty()) {
            return;
        }
        cacheClient.set(CACHE_SHOP_TYPE_KEY, types, CACHE_SHOP_TYPE_TTL, TimeUnit.MINUTES);
        log.info("预热店铺类型 {} 条", types.size());
    }

    private void warmupHotShops() {
        List<Shop> shops = shopService.query().orderByDesc("sold").last("LIMIT " + HOT_SHOP_LIMIT).list();
        for (Shop shop : shops) {
            String key = CACHE_HOT_SHOP_KEY + shop.getId();
            cacheClient.setWithLogicalExpire(key, shop, CACHE_HOT_SHOP_LOGICAL_TTL, TimeUnit.MINUTES);
        }
        log.info("预热热门店铺 {} 条（逻辑过期）", shops.size());
    }

    private void warmupShopGeo() {
        List<Shop> shops = shopService.list();
        for (Shop shop : shops) {
            if (shop.getX() == null || shop.getY() == null || shop.getTypeId() == null) {
                continue;
            }
            String key = SHOP_GEO_KEY + shop.getTypeId();
            stringRedisTemplate.opsForGeo().add(key, new Point(shop.getX(), shop.getY()), shop.getId().toString());
        }
        log.info("预热店铺 GEO {} 条", shops.size());
    }

    private void warmupShopBloomFilter() {
        RBloomFilter<Long> bloomFilter = redissonClient.getBloomFilter(SHOP_BLOOM_FILTER);
        if (!bloomFilter.isExists()) {
            bloomFilter.tryInit(10000, 0.01);
        }
        List<Shop> shops = shopService.list();
        for (Shop shop : shops) {
            bloomFilter.add(shop.getId());
        }
        log.info("预热店铺 Bloom Filter {} 条", shops.size());
    }

    private void warmupSeckillStock() {
        List<SeckillVoucher> vouchers = seckillVoucherService.list();
        LocalDateTime now = LocalDateTime.now();
        for (SeckillVoucher voucher : vouchers) {
            if (voucher.getEndTime() != null && voucher.getEndTime().isBefore(now)) {
                continue;
            }
            String stockKey = SECKILL_STOCK_KEY + voucher.getVoucherId();
            if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(stockKey))) {
                continue;
            }
            stringRedisTemplate.opsForValue().set(stockKey, voucher.getStock().toString());
            if (voucher.getEndTime() != null && voucher.getEndTime().isAfter(now)) {
                stringRedisTemplate.expire(stockKey, Duration.between(now, voucher.getEndTime()));
            }
        }
        log.info("预热秒杀库存 {} 条", vouchers.size());
    }
}
