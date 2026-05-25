package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.Result;
import com.hmdp.dto.MerchantShopVO;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Shop;
import com.hmdp.entity.Voucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.enums.UserRole;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.service.IVoucherService;
import com.hmdp.utils.CacheClient;
import com.hmdp.utils.SystemConstants;
import com.hmdp.utils.UserHolder;
import com.hmdp.utils.UvHelper;
import com.hmdp.bloom.BloomFilterDomain;
import com.hmdp.bloom.BloomFilterManager;
import com.hmdp.lock.DistributedLockTemplate;
import com.hmdp.lock.LockRequest;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Point;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {


    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private CacheClient cacheClient;

    @Resource
    private UvHelper uvHelper;

    @Resource
    private IVoucherService voucherService;

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private BloomFilterManager bloomFilterManager;

    @Resource
    private DistributedLockTemplate lockTemplate;

    @Override
    public Result queryById(Long id, String visitorKey) {
        if (!bloomFilterManager.mightContain(BloomFilterDomain.SHOP, id)) {
            return Result.fail("店铺不存在！");
        }
        Shop shop = queryShopFromCache(id);
        if (shop == null) {
            bloomFilterManager.recordFalsePositive(BloomFilterDomain.SHOP);
            return Result.fail("店铺不存在！");
        }
        uvHelper.recordShopUv(id, visitorKey);
        shop.setUv(uvHelper.countShopUv(id));
        return Result.ok(shop);
    }

    private Shop queryShopFromCache(Long id) {
        String rwKey = LOCK_SHOP_RW_KEY + id;
        return lockTemplate.execute(LockRequest.read(rwKey), () -> doQueryShopFromCache(id));
    }

    private Shop doQueryShopFromCache(Long id) {
        String hotKey = CACHE_HOT_SHOP_KEY + id;
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(hotKey))) {
            return cacheClient.queryWithLogicalExpire(
                    CACHE_HOT_SHOP_KEY, id, Shop.class, this::getById, CACHE_HOT_SHOP_LOGICAL_TTL, TimeUnit.MINUTES);
        }
        return cacheClient.queryWithPassThrough(
                CACHE_SHOP_KEY, id, Shop.class, this::getById, CACHE_SHOP_TTL, TimeUnit.MINUTES);
    }

    @Override
    @Transactional
    public Result saveShop(Shop shop) {
        save(shop);
        syncShopGeo(shop);
        bloomFilterManager.add(BloomFilterDomain.SHOP, shop.getId());
        return Result.ok(shop.getId());
    }

    @Override
    @Transactional
    public Result update(Shop shop) {
        Long id = shop.getId();
        if (id == null) {
            return Result.fail("店铺id不能为空");
        }
        lockTemplate.run(LockRequest.write(LOCK_SHOP_RW_KEY + id), () -> {
            updateById(shop);
            stringRedisTemplate.delete(CACHE_SHOP_KEY + id);
            stringRedisTemplate.delete(CACHE_HOT_SHOP_KEY + id);
            syncShopGeo(shop);
        });
        return Result.ok();
    }

    private void syncShopGeo(Shop shop) {
        if (shop.getId() == null || shop.getTypeId() == null || shop.getX() == null || shop.getY() == null) {
            return;
        }
        String key = SHOP_GEO_KEY + shop.getTypeId();
        stringRedisTemplate.opsForGeo().add(key, new Point(shop.getX(), shop.getY()), shop.getId().toString());
    }

    @Override
    public Result queryShopByType(Integer typeId, Integer current, Double x, Double y) {
        // 1.判断是否需要根据坐标查询
        if (x == null || y == null) {
            // 不需要坐标查询，按数据库查询
            Page<Shop> page = query()
                    .eq("type_id", typeId)
                    .page(new Page<>(current, SystemConstants.DEFAULT_PAGE_SIZE));
            // 返回数据
            return Result.ok(page.getRecords());
        }

        // 2.计算分页参数
        int from = (current - 1) * SystemConstants.DEFAULT_PAGE_SIZE;
        int end = current * SystemConstants.DEFAULT_PAGE_SIZE;

        // 3.查询redis、按照距离排序、分页。结果：shopId、distance
        String key = SHOP_GEO_KEY + typeId;
        GeoResults<RedisGeoCommands.GeoLocation<String>> results = stringRedisTemplate.opsForGeo()
                .radius(key,
                        new Circle(new Point(x, y), new Distance(5000, RedisGeoCommands.DistanceUnit.METERS)),
                        RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs().includeDistance().limit(end)
                );
        // 4.解析出id
        if (results == null) {
            return Result.ok(Collections.emptyList());
        }
        List<GeoResult<RedisGeoCommands.GeoLocation<String>>> list = results.getContent();
        if (list.size() <= from) {
            // 没有下一页了，结束
            return Result.ok(Collections.emptyList());
        }
        // 4.1.截取 from ~ end的部分
        List<Long> ids = new ArrayList<>(list.size());
        Map<String, Distance> distanceMap = new HashMap<>(list.size());
        list.stream().skip(from).forEach(result -> {
            // 4.2.获取店铺id
            String shopIdStr = result.getContent().getName();
            ids.add(Long.valueOf(shopIdStr));
            // 4.3.获取距离
            Distance distance = result.getDistance();
            distanceMap.put(shopIdStr, distance);
        });
        // 5.根据id查询Shop
        String idStr = StrUtil.join(",", ids);
        List<Shop> shops = query().in("id", ids).last("ORDER BY FIELD(id," + idStr + ")").list();
        for (Shop shop : shops) {
            shop.setDistance(distanceMap.get(shop.getId().toString()).getValue());
        }
        // 6.返回
        return Result.ok(shops);
    }

    @Override
    public Result queryMyShops() {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }
        List<Shop> shops;
        if (UserRole.ADMIN.name().equals(user.getRole())) {
            shops = query().orderByDesc("id").last("LIMIT 50").list();
        } else {
            shops = query().eq("owner_id", user.getId()).orderByDesc("id").list();
        }
        return Result.ok(shops);
    }

    @Override
    public Result queryMerchantDashboard() {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }
        List<Shop> shops;
        if (UserRole.ADMIN.name().equals(user.getRole())) {
            shops = query().orderByDesc("id").last("LIMIT 20").list();
        } else {
            shops = query().eq("owner_id", user.getId()).orderByDesc("id").list();
        }
        List<MerchantShopVO> vos = new ArrayList<>();
        for (Shop shop : shops) {
            MerchantShopVO vo = new MerchantShopVO();
            vo.setId(shop.getId());
            vo.setName(shop.getName());
            vo.setArea(shop.getArea());
            vo.setAddress(shop.getAddress());
            vo.setVoucherCount(voucherService.query().eq("shop_id", shop.getId()).count());
            List<Long> voucherIds = voucherService.query().eq("shop_id", shop.getId())
                    .list().stream().map(Voucher::getId).collect(java.util.stream.Collectors.toList());
            int used = 0;
            if (!voucherIds.isEmpty()) {
                used = voucherOrderService.query()
                        .in("voucher_id", voucherIds)
                        .eq("status", 3)
                        .count();
            }
            vo.setUsedCount(used);
            vo.setUv(uvHelper.countShopUv(shop.getId()));
            vos.add(vo);
        }
        return Result.ok(vos);
    }
}
