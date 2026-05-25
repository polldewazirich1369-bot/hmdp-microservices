package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import com.hmdp.utils.CacheClient;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.CACHE_SHOP_TYPE_KEY;
import static com.hmdp.utils.RedisConstants.CACHE_SHOP_TYPE_TTL;

@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {

    @Resource
    private CacheClient cacheClient;

    @Override
    public List<ShopType> queryTypeListCached() {
        String json = cacheClient.getString(CACHE_SHOP_TYPE_KEY);
        if (StrUtil.isNotBlank(json)) {
            return JSONUtil.toList(json, ShopType.class);
        }
        List<ShopType> types = query().orderByAsc("sort").list();
        if (!types.isEmpty()) {
            cacheClient.set(CACHE_SHOP_TYPE_KEY, types, CACHE_SHOP_TYPE_TTL, TimeUnit.MINUTES);
        }
        return types;
    }

    public void evictTypeCache() {
        cacheClient.delete(CACHE_SHOP_TYPE_KEY);
    }
}
