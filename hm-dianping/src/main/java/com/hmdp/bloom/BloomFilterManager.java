package com.hmdp.bloom;

import com.hmdp.config.BloomFilterProperties;
import com.hmdp.dto.BloomFilterStatusVO;
import com.hmdp.entity.Blog;
import com.hmdp.entity.Shop;
import com.hmdp.entity.Voucher;
import com.hmdp.service.IBlogService;
import com.hmdp.service.IShopService;
import com.hmdp.service.IVoucherService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import com.hmdp.lock.DistributedLockTemplate;
import com.hmdp.lock.LockRequest;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Component
public class BloomFilterManager {

    private static final int BATCH_SIZE = 1000;
    private static final String INIT_LOCK_PREFIX = "bloom:init:";
    private static final String REBUILD_LOCK_PREFIX = "bloom:rebuild:";

    @Resource
    private RedissonClient redissonClient;
    @Resource
    private DistributedLockTemplate lockTemplate;
    @Resource
    private BloomFilterProperties properties;
    @Resource
    private MeterRegistry meterRegistry;
    @Lazy
    @Resource
    private IShopService shopService;
    @Lazy
    @Resource
    private IBlogService blogService;
    @Lazy
    @Resource
    private IVoucherService voucherService;

    private final Map<BloomFilterDomain, Counter> rejectCounters = new EnumMap<>(BloomFilterDomain.class);
    private final Map<BloomFilterDomain, Counter> falsePositiveCounters = new EnumMap<>(BloomFilterDomain.class);
    private Timer rebuildTimer;

    @PostConstruct
    public void initMetrics() {
        rebuildTimer = Timer.builder("hmdp.bloom.rebuild")
                .description("Bloom filter rebuild duration")
                .register(meterRegistry);
        for (BloomFilterDomain domain : BloomFilterDomain.values()) {
            String tag = domain.name().toLowerCase();
            rejectCounters.put(domain, Counter.builder("hmdp.bloom.reject")
                    .tag("domain", tag)
                    .description("Bloom filter reject count")
                    .register(meterRegistry));
            falsePositiveCounters.put(domain, Counter.builder("hmdp.bloom.false_positive")
                    .tag("domain", tag)
                    .description("Bloom filter false positive count")
                    .register(meterRegistry));
        }
    }

    public boolean mightContain(BloomFilterDomain domain, Long id) {
        if (id == null) {
            return false;
        }
        BloomFilterProperties.DomainConfig config = getConfig(domain);
        if (config == null || !config.isEnabled()) {
            return true;
        }
        try {
            RBloomFilter<Long> filter = getFilter(config);
            if (!filter.isExists()) {
                ensureInitialized(domain);
                filter = getFilter(config);
            }
            if (!filter.isExists()) {
                log.warn("Bloom filter not ready for {}, fail-open={}", domain, properties.isFailOpen());
                return properties.isFailOpen();
            }
            if (!filter.contains(id)) {
                rejectCounters.get(domain).increment();
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("Bloom check failed for domain={}, id={}", domain, id, e);
            return properties.isFailOpen();
        }
    }

    public void add(BloomFilterDomain domain, Long id) {
        if (id == null) {
            return;
        }
        BloomFilterProperties.DomainConfig config = getConfig(domain);
        if (config == null || !config.isEnabled()) {
            return;
        }
        try {
            ensureInitialized(domain);
            getFilter(config).add(id);
        } catch (Exception e) {
            log.warn("Bloom add failed for domain={}, id={}", domain, id, e);
        }
    }

    public void recordFalsePositive(BloomFilterDomain domain) {
        Counter counter = falsePositiveCounters.get(domain);
        if (counter != null) {
            counter.increment();
        }
    }

    public void ensureInitialized(BloomFilterDomain domain) {
        BloomFilterProperties.DomainConfig config = getConfig(domain);
        if (config == null || !config.isEnabled()) {
            return;
        }
        RBloomFilter<Long> filter = getFilter(config);
        if (filter.isExists()) {
            return;
        }
        RLock lock = redissonClient.getLock(INIT_LOCK_PREFIX + domain.name());
        lock.lock();
        try {
            filter = getFilter(config);
            if (!filter.isExists()) {
                filter.tryInit(config.getExpectedInsertions(), config.getFalsePositiveProbability());
                log.info("Bloom filter initialized for {}", domain);
            }
        } finally {
            lock.unlock();
        }
    }

    public void rebuild(BloomFilterDomain domain) {
        BloomFilterProperties.DomainConfig config = getConfig(domain);
        if (config == null || !config.isEnabled()) {
            return;
        }
        LockRequest fairLock = LockRequest.builder()
                .type(com.hmdp.lock.LockType.FAIR)
                .key(REBUILD_LOCK_PREFIX + domain.name())
                .waitTimeMs(0)
                .build();
        boolean started = lockTemplate.tryRun(fairLock, () ->
                rebuildTimer.record(() -> doRebuild(domain, config)));
        if (!started) {
            log.warn("Bloom rebuild already in progress for {}", domain);
        }
    }

    private void doRebuild(BloomFilterDomain domain, BloomFilterProperties.DomainConfig config) {
        RBloomFilter<Long> filter = getFilter(config);
        if (filter.isExists()) {
            filter.delete();
        }
        filter.tryInit(config.getExpectedInsertions(), config.getFalsePositiveProbability());
        List<Long> ids = loadIds(domain);
        for (int i = 0; i < ids.size(); i += BATCH_SIZE) {
            int end = Math.min(i + BATCH_SIZE, ids.size());
            for (Long id : ids.subList(i, end)) {
                filter.add(id);
            }
        }
        log.info("Bloom filter rebuilt for {} with {} ids", domain, ids.size());
    }

    public void rebuildAll() {
        for (BloomFilterDomain domain : BloomFilterDomain.values()) {
            BloomFilterProperties.DomainConfig config = getConfig(domain);
            if (config != null && config.isEnabled()) {
                rebuild(domain);
            }
        }
    }

    public List<BloomFilterStatusVO> status() {
        List<BloomFilterStatusVO> list = new ArrayList<>();
        for (BloomFilterDomain domain : BloomFilterDomain.values()) {
            BloomFilterProperties.DomainConfig config = getConfig(domain);
            BloomFilterStatusVO vo = new BloomFilterStatusVO();
            vo.setDomain(domain.getConfigKey());
            if (config == null) {
                vo.setEnabled(false);
                list.add(vo);
                continue;
            }
            vo.setEnabled(config.isEnabled());
            vo.setExpectedInsertions(config.getExpectedInsertions());
            vo.setFalsePositiveProbability(config.getFalsePositiveProbability());
            if (config.isEnabled()) {
                RBloomFilter<Long> filter = getFilter(config);
                vo.setInitialized(filter.isExists());
                if (filter.isExists()) {
                    vo.setEstimatedSize(filter.count());
                }
            }
            list.add(vo);
        }
        return list;
    }

    private List<Long> loadIds(BloomFilterDomain domain) {
        switch (domain) {
            case SHOP:
                return shopService.list().stream().map(Shop::getId).collect(Collectors.toList());
            case BLOG:
                return blogService.list().stream().map(Blog::getId).collect(Collectors.toList());
            case VOUCHER:
                return voucherService.list().stream().map(Voucher::getId).collect(Collectors.toList());
            default:
                return new ArrayList<>();
        }
    }

    private BloomFilterProperties.DomainConfig getConfig(BloomFilterDomain domain) {
        if (properties.getDomains() == null) {
            return null;
        }
        return properties.getDomains().get(domain.getConfigKey());
    }

    private RBloomFilter<Long> getFilter(BloomFilterProperties.DomainConfig config) {
        return redissonClient.getBloomFilter(config.getRedisKey());
    }
}
