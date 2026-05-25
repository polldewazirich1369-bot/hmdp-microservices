package com.hmdp.config;

import com.hmdp.bloom.BloomFilterManager;
import com.hmdp.lock.annotation.DistributedLock;
import com.hmdp.lock.LockType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Slf4j
@Component
public class BloomFilterRebuildScheduler {

    @Resource
    private BloomFilterManager bloomFilterManager;

    @DistributedLock(type = LockType.FAIR, key = "'bloom:rebuild:scheduled'", waitTimeMs = 0)
    @Scheduled(cron = "${hmdp.bloom.rebuild-cron}")
    public void scheduledRebuild() {
        log.info("Starting scheduled Bloom filter rebuild");
        bloomFilterManager.rebuildAll();
        log.info("Scheduled Bloom filter rebuild finished");
    }
}
